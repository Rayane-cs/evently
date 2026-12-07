package com.evently.participant.service;

import com.evently.participant.model.Participant;

import java.util.Map;

/** Structured outcome for participant creation and update. */
public record ParticipantOperationResult(
        Outcome outcome,
        Participant participant,
        Map<String, String> errors) {

    public enum Outcome {
        SUCCESS,
        INVALID
    }

    public ParticipantOperationResult {
        errors = Map.copyOf(errors);
    }

    public static ParticipantOperationResult success(Participant participant) {
        return new ParticipantOperationResult(Outcome.SUCCESS, participant, Map.of());
    }

    public static ParticipantOperationResult invalid(Map<String, String> errors) {
        return new ParticipantOperationResult(Outcome.INVALID, null, errors);
    }

    public boolean successful() {
        return outcome == Outcome.SUCCESS;
    }
}
