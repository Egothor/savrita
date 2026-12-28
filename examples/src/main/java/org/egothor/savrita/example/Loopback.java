/*
 * SPDX-License-Identifier: BSD-3-Clause
 *
 * BSD 3-Clause License
 *
 * Copyright (c) 2026, Leo Galambos
 * All rights reserved.
 *
 * Redistribution and use in source and binary forms, with or without
 * modification, are permitted provided that the following conditions are met:
 *
 * 1. Redistributions of source code must retain the above copyright notice, this
 *    list of conditions and the following disclaimer.
 *
 * 2. Redistributions in binary form must reproduce the above copyright notice,
 *    this list of conditions and the following disclaimer in the documentation
 *    and/or other materials provided with the distribution.
 *
 * 3. Neither the name of the copyright holder nor the names of its
 *    contributors may be used to endorse or promote products derived from
 *    this software without specific prior written permission.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS"
 * AND ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE
 * IMPLIED WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE
 * DISCLAIMED. IN NO EVENT SHALL THE COPYRIGHT HOLDER OR CONTRIBUTORS BE LIABLE
 * FOR ANY DIRECT, INDIRECT, INCIDENTAL, SPECIAL, EXEMPLARY, OR CONSEQUENTIAL
 * DAMAGES (INCLUDING, BUT NOT LIMITED TO, PROCUREMENT OF SUBSTITUTE GOODS OR
 * SERVICES; LOSS OF USE, DATA, OR PROFITS; OR BUSINESS INTERRUPTION) HOWEVER
 * CAUSED AND ON ANY THEORY OF LIABILITY, WHETHER IN CONTRACT, STRICT LIABILITY,
 * OR TORT (INCLUDING NEGLIGENCE OR OTHERWISE) ARISING IN ANY WAY OUT OF THE USE
 * OF THIS SOFTWARE, EVEN IF ADVISED OF THE POSSIBILITY OF SUCH DAMAGE.
 */

package org.egothor.savrita.example;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import org.egothor.savrita.data.Resources.Problem;
import org.egothor.savrita.data.Source;

/**
 * Fixture-only HTTP service with a bounded worker pool and no external network targets.
 * The server binds to a loopback address and the client bypasses system proxies.
 */
final class Loopback implements Source<String, String>, AutoCloseable {
    static final int BODY_LIMIT = 1024;
    private final AtomicReference<String> receipt = new AtomicReference<>();
    private final CountDownLatch waiting = new CountDownLatch(1);
    private final CountDownLatch release = new CountDownLatch(1);
    private final ThreadPoolExecutor handlers = new ThreadPoolExecutor(2, 2, 0,
            TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(2), Thread.ofPlatform().daemon().factory());
    private final HttpClient client = HttpClient.newBuilder().proxy(HttpClient.Builder.NO_PROXY)
            .version(HttpClient.Version.HTTP_1_1).connectTimeout(Duration.ofSeconds(1)).build();
    private final HttpServer server;
    private final String origin;

    Loopback() throws IOException {
        InetAddress loopback = InetAddress.getLoopbackAddress();
        server = HttpServer.create(new InetSocketAddress(loopback, 0), 2);
        server.setExecutor(handlers);
        server.createContext("/", this::respond);
        server.start();
        String address = loopback.getHostAddress();
        String host = address.contains(":") ? "[" + address + "]" : address;
        origin = "http://" + host + ":" + server.getAddress().getPort();
    }

    boolean awaitRequest(long timeout, TimeUnit unit) throws InterruptedException {
        return waiting.await(timeout, unit);
    }

    private void respond(HttpExchange exchange) throws IOException {
        try (exchange) {
            String path = exchange.getRequestURI().getPath();
            if (path.equals("/timeout")) {
                waiting.countDown();
                try {
                    release.await(4, TimeUnit.SECONDS);
                } catch (InterruptedException stopped) {
                    Thread.currentThread().interrupt();
                }
                return;
            }
            if (path.startsWith("/mark/")) {
                String key = path.substring("/mark/".length());
                if (!exchange.getRequestMethod().equals("POST") || !Records.validKey(key)) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                receipt.set(key);
                // The change is durable for the fixture lifetime, but the client loses its reply.
                exchange.sendResponseHeaders(503, -1);
                return;
            }
            if (path.equals("/failure") || path.equals("/denied")) {
                exchange.sendResponseHeaders(path.equals("/denied") ? 403 : 503, -1);
                return;
            }
            String result;
            try {
                result = switch (path) {
                    case "/ok" -> "Loopback OK";
                    case "/empty" -> "";
                    case "/limit" -> "x".repeat(BODY_LIMIT);
                    case "/large" -> "x".repeat(BODY_LIMIT + 1);
                    default -> Records.respond(path);
                };
            } catch (Failure invalid) {
                exchange.sendResponseHeaders(400, -1);
                return;
            }
            byte[] body = result.getBytes(StandardCharsets.US_ASCII);
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
        }
    }

    /**
     * Sends a fixture probe to the loopback server using the remaining request deadline.
     *
     * @param query fixture route name, such as {@code ok}, {@code timeout} or {@code denied}
     * @param context request deadline and cancellation state
     * @return completed work containing the ASCII response body
     * @throws Failure if the route is unknown or the request fails
     */
    @Override
    public Work<String> load(String query, Context context) throws Exception {
        String path = switch (query) {
            case "ok", "empty", "failure", "timeout", "denied", "limit", "large" -> "/" + query;
            default -> throw new Failure(Problem.INVALID_REQUEST);
        };
        return Work.direct(CompletableFuture.completedFuture(request(path, context)));
    }

    String request(String path, Context context) throws Failure {
        long remaining = context.remainingNanos();
        if (remaining == 0) {
            throw new Failure(Problem.TIMEOUT);
        }
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(origin + path)).timeout(Duration.ofNanos(remaining));
        if (path.startsWith("/mark/")) {
            builder.POST(HttpRequest.BodyPublishers.noBody());
        }
        try {
            HttpResponse<java.io.InputStream> response = client.send(builder.build(), HttpResponse.BodyHandlers.ofInputStream());
            try (java.io.InputStream body = response.body()) {
                if (response.statusCode() != 200) {
                    throw new Failure(switch (response.statusCode()) {
                        case 400 -> Problem.INVALID_REQUEST;
                        case 403 -> Problem.FORBIDDEN;
                        default -> Problem.UNAVAILABLE;
                    });
                }
                byte[] bytes = body.readNBytes(BODY_LIMIT + 1);
                if (bytes.length > BODY_LIMIT) {
                    throw new Failure(Problem.INVALID_RESPONSE);
                }
                return new String(bytes, StandardCharsets.US_ASCII);
            }
        } catch (HttpTimeoutException expired) {
            throw new Failure(Problem.TIMEOUT, expired);
        } catch (IOException transport) {
            throw new Failure(Problem.UNAVAILABLE, transport);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            throw new Failure(Problem.CANCELLED, stopped);
        }
    }

    /**
     * Consumes the outstanding receipt without making a network request.
     *
     * @param key record key submitted for the write
     * @return true if the consumed receipt matches the key
     */
    boolean confirm(String key) {
        return key.equals(receipt.getAndSet(null));
    }

    /**
     * Stops the fixture server, retaining the client for unavailable-service tests.
     * The next request can exercise the unavailable-service path.
     */
    void stopServer() {
        server.stop(0);
    }

    /**
     * Releases the waiting fixture request and shuts down the server, workers and HTTP client.
     * The waiting handler is released before the worker pool shuts down.
     */
    @Override
    public void close() {
        release.countDown();
        stopServer();
        handlers.shutdownNow();
        client.shutdownNow();
    }
}
