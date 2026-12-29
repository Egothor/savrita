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

import org.egothor.savrita.layout.Rect;

/**
 * Immutable, non-consuming semantic observations. Subscriptions belong to the
 * registering UI thread. There is no replay. Closing a subscription is idempotent.
 */
public final class Observation {
    private Observation() {}

    /**
     * A registration belongs to the subscribing UI thread. Detaching the source or closing its owner
     * retires the registration automatically.
     */
    @FunctionalInterface
    public interface Subscription extends AutoCloseable {
        /**
         * Releases this registration on its owner thread. Repeated closure is harmless and does not undo a
         * callback already in progress.
         */
        @Override void close();
    }

    /**
     * Identifies the origin of a committed change when known. The origin is contextual information for
     * observers and does not grant permission to handle input.
     */
    public enum Cause {
        /**
         * The transition arose during key routing. This includes shortcuts translated to mnemonic input.
         */
        KEYBOARD,
        /**
         * The transition arose during pointer routing. A press, movement or release can supply this origin.
         */
        POINTER,
        /**
         * An application operation changed the state directly. The caller need not have routed an input
         * event.
         */
        PROGRAMMATIC,
        /**
         * A bound value changed during synchronization. The receiving control reports the resulting state.
         */
        BINDING,
        /**
         * An allocation or layout decision changed the visible state. A repaint alone does not establish a
         * transition.
         */
        LAYOUT,
        /**
         * An attachment or scope changed. Loss of capture during detachment can have this origin.
         */
        LIFECYCLE,
        /**
         * The source could not establish the origin. No input device can be inferred from this value.
         */
        UNKNOWN
    }

    /**
     * Reports how a command attempt ended. A completed invocation means the handler returned normally, even
     * if it scheduled further work.
     */
    public enum Result {
        /**
         * The command handler returned normally. The result describes the invocation, even when work
         * continues asynchronously.
         */
        COMPLETED,
        /**
         * Availability prevented execution. The handler did not run.
         */
        DENIED,
        /**
         * The handler threw an exception. The result identifies the failure without carrying the exception
         * object.
         */
        FAILED,
        /**
         * Capture ended before invocation. The command handler did not run.
         */
        CANCELLED
    }

    /**
     * Identifies the surface that routed a command. Several surfaces may invoke the same command identity.
     */
    public enum Surface {
        /**
         * A button routed the command. The gesture may have started on the keyboard or with a pointer.
         */
        BUTTON,
        /**
         * A command bar routed the action. Its selected position is separate from the invocation result.
         */
        ACTION_BAR,
        /**
         * A menu entry initiated the command. The menu may already have closed when the result is
         * delivered.
         */
        MENU,
        /**
         * A status item routed the action. Keyboard and pointer activation share the command.
         */
        STATUS,
        /**
         * The window invoked its default action directly. No matching button handled the gesture.
         */
        DEFAULT,
        /**
         * The root matched a shortcut. This route does not require focus on a command surface.
         */
        SHORTCUT,
        /**
         * A declared action supplied the route. The command identity remains available independently of its
         * binding.
         */
        ACTION_SET
    }

    /**
     * Describes changes in stack membership, activation and zoom. A window may remain open while another
     * window becomes active.
     */
    public enum WindowKind {
        /**
         * The window joined the stack. Activation is reported separately when it becomes the active window.
         */
        OPENED,
        /**
         * The window became active. This transition can occur for an existing stack member.
         */
        ACTIVATED,
        /**
         * The window lost activation. It can remain in the stack beneath another window.
         */
        DEACTIVATED,
        /**
         * The window left the stack. Its scope identifies the removed window.
         */
        CLOSED,
        /**
         * The window entered its enlarged state. The original geometry is available for restoration.
         */
        ZOOMED,
        /**
         * The window left its enlarged state. The restored allocation is subject to the available screen
         * space.
         */
        RESTORED
    }

    /**
     * Records the disposition of a built-in dialog. Explicit cancellation and dismissal without a decision
     * are distinct outcomes.
     */
    public enum DialogResult {
        /**
         * The user confirmed or acknowledged the dialog. The result describes the decision rather than
         * later application work.
         */
        CONFIRMED,
        /**
         * The user explicitly cancelled the dialog. Dismissal without a decision has a separate result.
         */
        CANCELLED,
        /**
         * The dialog closed without a decision. A caller can distinguish this from an explicit
         * cancellation.
         */
        DISMISSED
    }

    /**
     * Explains why a menu level closed. The reason is independent of the eventual success of a command.
     */
    public enum Dismissal {
        /**
         * An action was attempted. The invocation result reports whether the command actually succeeded.
         */
        ACTIVATION,
        /**
         * Escape dismissed the menu. The dismissal does not imply activation of the highlighted item.
         */
        ESCAPE,
        /**
         * Navigation returned to the parent menu. The child level closed while the parent remained
         * available.
         */
        BACK,
        /**
         * Focus traversal ended the menu interaction. The next focus target is determined by the owning
         * scope.
         */
        TRAVERSAL,
        /**
         * Another entry or level displaced the current menu. The previous popup no longer owns the
         * interaction.
         */
        REPLACED,
        /**
         * Focus or popup ownership ended. A pending pointer activation cannot survive that loss.
         */
        BLUR,
        /**
         * An application operation closed the menu explicitly. No input gesture is required.
         */
        PROGRAMMATIC
    }

    /**
     * Identifies a scope within one root. The serial is local to that root and the modal flag
     * describes the scope’s interaction barrier.
     *
     * @param root opaque token distinguishing independent root owners
     * @param serial scope sequence, zero for base
     * @param modal whether this scope prevents interaction with underlying windows
     */
    public record ScopeId(Object root, long serial, boolean modal) {}

    /**
     * Identifies one attachment of a node to a scope. Reusing the local ID after detachment
     * does not identify the original attachment.
     *
     * @param scope owner scope
     * @param id local node ID
     * @param generation attachment sequence
     */
    public record Target(ScopeId scope, String id, long generation) {}

    /**
     * Groups changes to tab selection and availability for one strip. Keyboard focus is reported separately
     * through {@link FocusChange}.
     */
    public sealed interface TabChange permits TabSelection, TabAvailability {
        /**
         * Identifies the tab strip that produced the change. The attachment distinguishes different
         * instances with the same local ID.
         *
         * @return owning strip
         */
        Target strip();
        /**
         * Identifies how the tab transition arose. A layout adjustment can select a fallback page without a
         * user gesture.
         *
         * @return origin
         */
        Cause cause();
    }

    /**
     * Selection, including fallback on layout.
     *
     * @param strip owning strip
     * @param before previous page or null
     * @param after selected page or null
     * @param cause origin
     */
    public record TabSelection(Target strip, Target before, Target after, Cause cause) implements TabChange {}

    /**
     * Local page availability, independent of clipping.
     *
     * @param strip owning strip
     * @param page affected page
     * @param wasEnabled old local enabled flag
     * @param wasShown old layout participation
     * @param enabled current local enabled flag
     * @param shown current layout participation
     * @param cause origin
     */
    public record TabAvailability(Target strip, Target page, boolean wasEnabled, boolean wasShown,
                                  boolean enabled, boolean shown, Cause cause) implements TabChange {}

    /**
     * Local viewport, including discrete pages with a partial final page.
     *
     * @param extent measured content length
     * @param page viewport length
     * @param offset first visible cell
     * @param maximum last permitted start
     */
    public record Viewport(int extent, int page, int offset, int maximum) {}

    /**
     * Local scroll region transition.
     *
     * @param target region attachment
     * @param axis direction
     * @param kind range or gesture milestone
     * @param before old viewport
     * @param after current viewport
     * @param cause origin
     */
    public record ScrollChange(Target target, ScrollBar.Axis axis, ScrollBar.Kind kind,
                               Viewport before, Viewport after, Cause cause) {}

    /**
     * A stack replaced its active page.
     *
     * @param stack container attachment
     * @param before previous page, null before selection
     * @param after current page, null when no page is available
     * @param cause origin of selection or fallback
     */
    public record StackChange(Target stack, Target before, Target after, Cause cause) {}

    /**
     * The effective split position moved after allocation and clamping.
     *
     * @param target split pane attachment
     * @param axis direction of movement
     * @param before previous first-pane length in cells
     * @param after new first-pane length in cells
     * @param cause origin of the move or layout adjustment
     */
    public record DividerChange(Target target, ScrollBar.Axis axis, int before, int after, Cause cause) {}

    /**
     * Local list or directory allocation in rows.
     *
     * @param first zero-based first entry, zero when closed or empty
     * @param capacity available rows, zero for a closed combo
     * @param count number of entries in the current option set or listing
     */
    public record ListViewport(int first, int capacity, int count) {}

    /**
     * A local option or directory viewport changed.
     *
     * @param target attachment or null for a standalone control
     * @param before previous allocation
     * @param after new allocation
     * @param cause origin
     */
    public record ListViewportChange(Target target, ListViewport before, ListViewport after, Cause cause) {}

    /**
     * Effective focus, including restoration.
     *
     * @param previous old target or null
     * @param current new target or null
     * @param cause origin
     */
    public record FocusChange(Target previous, Target current, Cause cause) {}

    /**
     * Change of active input scope.
     *
     * @param previous old scope
     * @param current new scope
     * @param cause origin
     */
    public record ScopeChange(ScopeId previous, ScopeId current, Cause cause) {}

    /**
     * Effective availability and exposure.
     *
     * @param enabled enabled through the ancestor chain and local control
     * @param visible at least one exposed cell
     */
    public record NodeState(boolean enabled, boolean visible) {}

    /**
     * A change to the effective node state.
     *
     * @param target attachment
     * @param previous prior state
     * @param current committed state
     * @param cause origin
     */
    public record NodeChange(Target target, NodeState previous, NodeState current, Cause cause) {}

    /**
     * Lifecycle or zoom transition.
     *
     * @param scope window identity
     * @param kind actual milestone
     * @param before prior bounds or null
     * @param after resulting bounds or null
     * @param cause origin
     */
    public record WindowChange(ScopeId scope, WindowKind kind, Rect before, Rect after, Cause cause) {}

    /**
     * Records the outcome of a built-in dialog. The scope distinguishes the completed dialog
     * from other windows and the result distinguishes explicit cancellation from dismissal.
     *
     * @param scope dialog identity
     * @param result disposition
     * @param cause origin
     */
    public record DialogOutcome(ScopeId scope, DialogResult result, Cause cause) {}

    /**
     * Reports the outcome of a command attempt independently of selection. The surface identifies
     * the route and the result distinguishes completion, denial, failure and cancellation.
     *
     * @param target attachment or null for a standalone control
     * @param surface originating surface
     * @param commandId stable command ID
     * @param result invocation outcome
     * @param cause origin
     */
    public record Activation(Target target, Surface surface, String commandId, Result result, Cause cause) {}

    /**
     * Reports an interaction at one menu level. Ancestor subscriptions can also receive the event.
     * The level and menu identity locate the origin independently of the observer.
     *
     * @param target owner or null when standalone
     * @param level zero-based nesting depth
     * @param menuId level identity
     * @param kind interaction
     * @param previous prior highlight or null
     * @param current new highlight or activated ID, null on close
     * @param dismissal closure reason or null
     * @param cause origin
     */
    public record MenuChange(Target target, int level, String menuId, Controls.Menu.Kind kind, String previous, String current, Dismissal dismissal, Cause cause) {}

    /**
     * Sampled actionable menu state.
     *
     * @param enabled effective availability
     * @param check mark or null
     * @param radio whether this option is selected, or null for a non-radio item
     */
    public record ItemState(boolean enabled, Controls.Menu.CheckState check, Boolean radio) {}

    /**
     * A changed menu item sampled at its existing evaluation point.
     *
     * @param target owner or null when standalone
     * @param menuId level identity
     * @param commandId stable item ID
     * @param previous item state at the preceding sample
     * @param current item state at the new sample
     * @param cause origin
     */
    public record ItemChange(Target target, String menuId, String commandId, ItemState previous, ItemState current, Cause cause) {}

    /**
     * Reports a committed change to a binary control. Repeating the current setting produces no event.
     *
     * @param source observed owner
     * @param target attachment or null when standalone
     * @param previous preceding checked state
     * @param current resulting checked state
     * @param cause origin
     */
    public record BooleanChange(BooleanValue source, Target target, boolean previous, boolean current, Cause cause) {}

    /**
     * Reports a change to the effective bounded value. A step clamped to the existing value produces no change.
     *
     * @param source observed owner
     * @param target attachment or null when standalone
     * @param previous preceding bounded integer
     * @param current resulting bounded integer
     * @param cause origin
     */
    public record IntChange(IntValue source, Target target, int previous, int current, Cause cause) {}

    /**
     * Reports a change between clear, checked and mixed states. Activating a mixed check resolves it to checked.
     *
     * @param source observed owner
     * @param target attachment or null when standalone
     * @param previous preceding three-state check value
     * @param current resulting three-state check value
     * @param cause origin
     */
    public record TriStateChange(TriStateChanges source, Target target, TriStateChanges.State previous, TriStateChanges.State current, Cause cause) {}

    /**
     * One edit or viewport transition. Positions count graphemes and offsets use cells.
     *
     * @param source observed owner
     * @param target attachment or null when standalone
     * @param previous preceding ordinary text
     * @param current resulting ordinary text
     * @param priorCaret prior grapheme offset
     * @param caret current grapheme offset
     * @param priorTop prior first line
     * @param top current first line
     * @param priorLeft prior horizontal offset in cells
     * @param left current horizontal offset in cells
     * @param cause origin
     */
    public record TextChange(TextChanges source, Target target, String previous, String current, int priorCaret, int caret, int priorTop, int top, int priorLeft, int left, Cause cause) {}

    /**
     * Reports a committed confidential edit. The event carries no content, length or caret position.
     * A rejected edit or a repeated assignment of the same value produces no secret change.
     *
     * @param source observed owner
     * @param target attachment or null when standalone
     * @param cause origin
     */
    public record SecretChange(SecretChanges source, Target target, Cause cause) {}

    /**
     * Describes validation and rejection independently. When both flags are set,
     * {@link #code()} reports rejection first and exposes no input or diagnostic text.
     *
     * @param target attachment or null when standalone
     * @param invalid validation error present
     * @param rejected edit rejected
     * @param cause origin
     */
    public record Validation(Target target, boolean invalid, boolean rejected, Cause cause) {
        /**
         * Reports a safe outcome without returning input or application messages.
         *
         * @return clear, invalid or rejected
         */
        public ValidationCode code() {
            return rejected ? ValidationCode.REJECTED : invalid ? ValidationCode.INVALID : ValidationCode.CLEAR;
        }
    }

    /**
     * Classifies validation and edit outcomes without exposing the rejected input. These codes are safe to
     * use in confidential field observations.
     */
    public enum ValidationCode {
        /**
         * The validation outcome contains no error. A later edit may require another check.
         */
        CLEAR,
        /**
         * Validation failed for the current value. The code does not disclose the offending contents.
         */
        INVALID,
        /**
         * The editor refused an attempted mutation. Its previous value remains in place.
         */
        REJECTED
    }

    /**
     * Reports a change in local access flags. Effective availability can also depend on ancestor
     * state and is reported separately for an attached node.
     *
     * @param target attachment or null when standalone
     * @param enabled whether the local control accepts interaction
     * @param readOnly whether edits are prohibited
     * @param cause origin
     */
    public record Access(Target target, boolean enabled, boolean readOnly, Cause cause) {}

    /**
     * Reports a slider capture milestone. Movement can change the integer value before release,
     * and cancellation leaves already applied movement in place.
     *
     * @param source observed owner
     * @param target attachment or null when standalone
     * @param kind actual transition
     * @param cause origin
     */
    public record Gesture(IntValue source, Target target, GestureKind kind, Cause cause) {}

    /**
     * Describes a choice transition using unique captions as stable IDs. Each delta contains at most
     * 256 IDs. A highlight can move before selection, and commitment precedes popup closure.
     *
     * @param source observed owner
     * @param target attachment or null when standalone
     * @param popupSerial opening sequence of this combo, zero before the first opening
     * @param kind actual transition
     * @param previous preceding option caption associated with the event, or null when absent
     * @param current resulting option caption associated with the event, or null when absent
     * @param added option IDs newly included in the selection
     * @param removed option IDs no longer selected
     * @param reason popup dismissal or null
     * @param cause origin
     */
    public record ChoiceChange(SelectionChanges source, Target target, long popupSerial, ChoiceKind kind, String previous, String current, java.util.Set<String> added, java.util.Set<String> removed, Dismissal reason, Cause cause) {
        /**
         * Copies the added and removed option IDs into immutable sets. The event remains independent of
         * later changes to the caller’s collections.
         */
        public ChoiceChange {
            added = java.util.Set.copyOf(added);
            removed = java.util.Set.copyOf(removed);
        }
    }

    /**
     * Records changes to calendar navigation, selection or marks. The highlighted date can move
     * independently of the selected date. Each mark set contains at most 366 dates.
     *
     * @param source observed owner
     * @param target attachment or null when standalone
     * @param priorHighlight date highlighted before navigation
     * @param highlight date highlighted after navigation
     * @param previous preceding selected date, or null without a selection
     * @param current resulting selected date, or null without a selection
     * @param priorMarks marked dates before the transition
     * @param marks marked dates after the transition
     * @param cause origin
     */
    public record DateChange(DatePicker source, Target target, java.time.LocalDate priorHighlight, java.time.LocalDate highlight, java.time.LocalDate previous, java.time.LocalDate current, java.util.Set<java.time.LocalDate> priorMarks, java.util.Set<java.time.LocalDate> marks, Cause cause) {
        /**
         * Copies both mark sets into immutable snapshots. A later calendar update cannot alter the dates
         * reported for this transition.
         */
        public DateChange {
            priorMarks = java.util.Set.copyOf(priorMarks);
            marks = java.util.Set.copyOf(marks);
        }
    }

    /**
     * Reports a form milestone with the current dirty flag and diagnostic field IDs.
     * The snapshot excludes field values, including confidential input.
     *
     * @param source observed owner
     * @param kind actual transition
     * @param dirty whether the draft or registered fields differ from the baseline
     * @param errors invalid field identifiers
     * @param cause origin
     */
    public record FormChange(FormChanges source, FormKind kind, boolean dirty, java.util.List<String> errors, Cause cause) {
        /**
         * Copies the diagnostic field IDs into an immutable list. Only identifiers belong in the list,
         * including for confidential fields.
         */
        public FormChange {
            errors = java.util.List.copyOf(errors);
        }
    }

    /**
     * Distinguishes capture from completion and cancellation. A gesture can change the model before capture
     * ends.
     */
    public enum GestureKind {
        /**
         * A gesture acquired capture. Subsequent movement may update the model before release.
         */
        STARTED,
        /**
         * A captured gesture ended normally. The final state includes any changes already made during
         * movement.
         */
        FINISHED,
        /**
         * Capture ended without normal completion. Previously applied movement is retained.
         */
        CANCELLED
    }

    /**
     * Describes choice navigation, commitment and popup lifetime. A change of highlight alone does not
     * establish a new committed value.
     */
    public enum ChoiceKind {
        /**
         * The active option changed. The previous and current captions describe navigation rather than
         * acceptance.
         */
        HIGHLIGHT,
        /**
         * The selected options changed. The added and removed IDs identify the membership delta.
         */
        SELECTION,
        /**
         * The popup closed by activation. The event reports the previous and resulting choice even when the value is unchanged.
         */
        COMMITTED,
        /**
         * The available options changed. Consumers can inspect the source for its current choices.
         */
        OPTIONS,
        /**
         * The combo popup opened. Its serial identifies this opening across subsequent changes.
         */
        OPENED,
        /**
         * The popup closed. The dismissal reason describes how this opening ended.
         */
        CLOSED,
        /**
         * An uncommitted preview was abandoned. The resulting highlight reflects the restored position.
         */
        PREVIEW_CANCELLED
    }

    /**
     * Identifies a validation, dirty-state or submission milestone. The source determines which stages
     * occur and the event carries only safe diagnostic identifiers.
     */
    public enum FormKind {
        /**
         * A validation pass completed. Inspect the error identifiers to determine whether submission can
         * proceed.
         */
        VALIDATED,
        /**
         * The set of reported field errors changed. The event contains identifiers rather than field
         * contents.
         */
        DIAGNOSTICS,
        /**
         * The comparison with the baseline changed. The dirty flag distinguishes a new edit from a return
         * to the baseline.
         */
        DIRTY,
        /**
         * The draft accepted the candidate. Submission follows acceptance in the confirmation path.
         */
        ACCEPTED,
        /**
         * The form reached submission. A later failure can still prevent successful application.
         */
        SUBMITTED,
        /**
         * Validation or confirmation declined the candidate. The draft does not transfer the rejected value
         * to the application.
         */
        REJECTED,
        /**
         * The draft was cancelled. A pending candidate is discarded without transferring it to the
         * application.
         */
        CANCELLED,
        /**
         * The application callback returned successfully. The confirmed record has passed to the
         * application.
         */
        APPLIED,
        /**
         * Form processing failed. The notification identifies the milestone without exposing the exception
         * or input values.
         */
        FAILED
    }
}
