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

package org.egothor.savrita.ui;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Owns registrations acquired together on a single owner thread. Closing the group
 * releases its handles in reverse acquisition order, including after partial setup.
 * The group does not schedule or deliver events.
 */
public final class Subscriptions implements Observation.Subscription {
    private final List<Observation.Subscription> handles = new ArrayList<>();
    private boolean closed;

    /**
     * Creates an empty group for the calling owner.
     */
    public Subscriptions() {}

    /**
     * Transfers ownership of a registration. A closed group releases the supplied
     * handle immediately before rejecting it.
     *
     * @param handle acquired registration
     * @throws NullPointerException if the handle is null
     * @throws IllegalStateException if the group has closed
     */
    public void add(Observation.Subscription handle) {
        Objects.requireNonNull(handle);
        if (closed) {
            handle.close();
            throw new IllegalStateException("Closed subscription group");
        }
        handles.add(handle);
    }

    /**
     * Releases each handle once. The first failure is propagated after cleanup,
     * with subsequent distinct failures suppressed. Repeated calls have no effect.
     */
    @Override public void close() {
        release(false);
    }

    void retire() {
        release(true);
    }

    private void release(boolean retire) {
        if (closed) {
            return;
        }
        closed = true;
        Throwable failure = null;
        for (Observation.Subscription handle : handles.reversed()) {
            try {
                if (retire) {
                    Delivery.retire(handle);
                } else {
                    handle.close();
                }
            } catch (RuntimeException | Error error) {
                if (failure == null) {
                    failure = error;
                } else if (failure != error) {
                    failure.addSuppressed(error);
                }
            }
        }
        handles.clear();
        if (failure instanceof RuntimeException error) {
            throw error;
        }
        if (failure instanceof Error error) {
            throw error;
        }
    }
}
