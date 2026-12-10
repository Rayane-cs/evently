ALTER TABLE registrations
    MODIFY status ENUM('REGISTERED','WAITLISTED','ATTENDED','ABSENT','CANCELLED')
        NOT NULL DEFAULT 'REGISTERED';

ALTER TABLE registrations
    DROP INDEX uq_registration,
    ADD COLUMN active_registration TINYINT
        GENERATED ALWAYS AS (CASE WHEN status = 'CANCELLED' THEN NULL ELSE 1 END) STORED,
    ADD CONSTRAINT uq_active_registration
        UNIQUE (event_id, participant_id, active_registration);
