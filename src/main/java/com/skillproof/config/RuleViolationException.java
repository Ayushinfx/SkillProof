package com.skillproof.config;

/**
 * A business rule was broken: a duplicate submission, a self-endorsement, an
 * invalid file, or a transition that is not allowed from the current state.
 *
 * <p>These are expected outcomes of ordinary use rather than faults, so the
 * controllers turn them into a flash message on the page the user came from,
 * not an error screen.
 */
public class RuleViolationException extends RuntimeException {

    public RuleViolationException(String message) {
        super(message);
    }
}
