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

/**
 * Coordinates asynchronous reads, page subscriptions and guarded mutations for one UI session.
 *
 * <p>Create a {@link Resources} controller on the UI thread and call {@link Resources#advance()}
 * to publish completed requests and process posted updates. A {@link Source} runs on a worker
 * and supplies separate signals for its result and the end of local work. This distinction
 * keeps abandoned work charged against the controller's capacity until it actually stops.
 *
 * <p>Use {@link Resources#resource()} for individual values and {@link Resources#page(PageSource, PageSource.Request)}
 * for bounded collections. Close each page lease when its view stops displaying the page.
 * Changing the authorization scope clears retained values and invalidates selections.
 *
 * <p>For local temporary collections, create a {@link SpillableObjectStore} with
 * shared memory and disk limits. A {@link SpillableRecordStore} appends typed records,
 * exposes bounded pages, and produces independent sorted snapshots. Storage and
 * sorting are synchronous worker operations. Release page leases, record stores
 * and then the shared object store in that order. Keep each active owner reachable
 * throughout its work. Abandoned leases can be reclaimed on later admission or
 * writes, without a deadline. Spilling requires verified owner-only access at
 * creation. A zero disk budget keeps the store in RAM. Compression provides no secrecy.
 */
package org.egothor.savrita.data;
