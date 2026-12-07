CREATE INDEX idx_registrations_event_status_fifo
    ON registrations (event_id, status, registered_at, id);

CREATE TRIGGER trg_registrations_capacity_before_insert
BEFORE INSERT ON registrations
FOR EACH ROW
BEGIN
    DECLARE event_capacity INT DEFAULT NULL;
    DECLARE event_is_archived TINYINT DEFAULT 0;
    DECLARE event_is_cancelled TINYINT DEFAULT 0;
    DECLARE occupied_count INT DEFAULT 0;

    SELECT max_participants, archived, cancelled
      INTO event_capacity, event_is_archived, event_is_cancelled
      FROM events
      WHERE id = NEW.event_id
      FOR UPDATE;

    IF event_capacity IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Registration event does not exist';
    END IF;
    IF event_is_archived = 1 OR event_is_cancelled = 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Registration event is not active';
    END IF;
    IF NEW.status IN ('REGISTERED', 'ATTENDED', 'ABSENT') THEN
        SELECT COUNT(*)
          INTO occupied_count
          FROM registrations
          WHERE event_id = NEW.event_id
            AND status IN ('REGISTERED', 'ATTENDED', 'ABSENT');
        IF occupied_count >= event_capacity THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Event capacity exceeded';
        END IF;
    END IF;
END;

CREATE TRIGGER trg_registrations_capacity_before_update
BEFORE UPDATE ON registrations
FOR EACH ROW
BEGIN
    DECLARE event_capacity INT DEFAULT NULL;
    DECLARE event_is_archived TINYINT DEFAULT 0;
    DECLARE event_is_cancelled TINYINT DEFAULT 0;
    DECLARE occupied_count INT DEFAULT 0;

    SELECT max_participants, archived, cancelled
      INTO event_capacity, event_is_archived, event_is_cancelled
      FROM events
      WHERE id = NEW.event_id
      FOR UPDATE;

    IF event_capacity IS NULL THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Registration event does not exist';
    END IF;
    IF event_is_archived = 1 OR event_is_cancelled = 1 THEN
        SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Registration event is not active';
    END IF;
    IF NEW.status IN ('REGISTERED', 'ATTENDED', 'ABSENT') THEN
        SELECT COUNT(*)
          INTO occupied_count
          FROM registrations
          WHERE event_id = NEW.event_id
            AND status IN ('REGISTERED', 'ATTENDED', 'ABSENT')
            AND id <> OLD.id;
        IF occupied_count >= event_capacity THEN
            SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'Event capacity exceeded';
        END IF;
    END IF;
END;
