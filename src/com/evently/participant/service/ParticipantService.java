package com.evently.participant.service;

import com.evently.core.DataChangeBus;
import com.evently.core.db.Database;
import com.evently.participant.dao.ParticipantDao;
import com.evently.participant.model.Participant;

import java.nio.charset.StandardCharsets;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Validation and persistence coordination for participants. */
public final class ParticipantService {
    private static final Logger LOGGER = Logger.getLogger(ParticipantService.class.getName());
    private static final Pattern NAME_PATTERN = Pattern.compile("^[\\p{L} '-]+$");
    private static final Pattern EMAIL_PATTERN =
            Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private static final Pattern PHONE_PATTERN =
            Pattern.compile("^(?:\\+213|0)[567]\\d{8}$");
    private static final int MAX_NOTES_BYTES = 65_535;

    private final ParticipantDao participantDao;

    public ParticipantService(Database database) {
        this(new ParticipantDao(database));
    }

    public ParticipantService(ParticipantDao participantDao) {
        this.participantDao = participantDao;
    }

    public ParticipantOperationResult create(Participant participant) {
        if (participant == null) {
            return invalid("participant", "Participant data is required.");
        }
        Map<String, String> errors = validate(participant);
        if (!errors.isEmpty()) {
            return ParticipantOperationResult.invalid(errors);
        }

        Participant normalized = normalize(participant);
        try {
            addDuplicateErrors(normalized, null, errors);
            if (!errors.isEmpty()) {
                return ParticipantOperationResult.invalid(errors);
            }

            int id = participantDao.insert(normalized);
            Optional<Participant> saved = participantDao.findById(id);
            if (saved.isEmpty()) {
                throw new SQLException("Participant was inserted but could not be read back.");
            }
            DataChangeBus.post(DataChangeBus.ChangeType.PARTICIPANT_CREATED);
            return ParticipantOperationResult.success(saved.get());
        } catch (SQLException exception) {
            ParticipantOperationResult duplicate = duplicateResult(
                    exception, normalized, null, "create");
            if (duplicate != null) {
                return duplicate;
            }
            LOGGER.log(Level.SEVERE, "Unable to create participant.", exception);
            throw new ParticipantDataException("Could not create the participant.", exception);
        }
    }

    public ParticipantOperationResult update(Participant participant) {
        if (participant == null) {
            return invalid("participant", "Participant data is required.");
        }
        if (participant.id() == null || participant.id() <= 0) {
            return invalid("id", "A valid participant ID is required.");
        }
        Map<String, String> errors = validate(participant);
        if (!errors.isEmpty()) {
            return ParticipantOperationResult.invalid(errors);
        }

        Participant normalized = normalize(participant);
        try {
            if (participantDao.findById(participant.id()).isEmpty()) {
                return invalid("id", "Participant not found.");
            }

            long excludedId = participant.id().longValue();
            addDuplicateErrors(normalized, excludedId, errors);
            if (!errors.isEmpty()) {
                return ParticipantOperationResult.invalid(errors);
            }

            if (!participantDao.update(normalized)) {
                return invalid("id", "Participant not found.");
            }
            Optional<Participant> saved = participantDao.findById(participant.id());
            if (saved.isEmpty()) {
                return invalid("id", "Participant not found.");
            }
            DataChangeBus.post(DataChangeBus.ChangeType.PARTICIPANT_UPDATED);
            return ParticipantOperationResult.success(saved.get());
        } catch (SQLException exception) {
            ParticipantOperationResult duplicate = duplicateResult(
                    exception, normalized, participant.id().longValue(), "update");
            if (duplicate != null) {
                return duplicate;
            }
            LOGGER.log(Level.SEVERE, "Unable to update participant.", exception);
            throw new ParticipantDataException("Could not update the participant.", exception);
        }
    }

    public boolean archive(long id) {
        try {
            boolean archived = participantDao.archive(id);
            if (archived) {
                DataChangeBus.post(DataChangeBus.ChangeType.PARTICIPANT_ARCHIVED);
            }
            return archived;
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to archive participant.", exception);
            throw new ParticipantDataException("Could not archive the participant.", exception);
        }
    }

    public Optional<Participant> findById(long id) {
        try {
            return participantDao.findById(id);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to find participant.", exception);
            throw new ParticipantDataException("Could not load the participant.", exception);
        }
    }

    public Optional<Participant> findByIdIncludingArchived(long id) {
        try {
            return participantDao.findByIdIncludingArchived(id);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to find participant including archived records.", exception);
            throw new ParticipantDataException("Could not load the participant.", exception);
        }
    }

    public List<Participant> search(String query) {
        try {
            return participantDao.search(query);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to search participants.", exception);
            throw new ParticipantDataException("Could not search participants.", exception);
        }
    }

    public List<Participant> searchByFirstName(String firstName) {
        try {
            return participantDao.searchByFirstName(firstName);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to search participants by first name.", exception);
            throw new ParticipantDataException("Could not search participants.", exception);
        }
    }

    public List<Participant> searchByLastName(String lastName) {
        try {
            return participantDao.searchByLastName(lastName);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to search participants by last name.", exception);
            throw new ParticipantDataException("Could not search participants.", exception);
        }
    }

    public List<Participant> searchByEmail(String email) {
        try {
            return participantDao.searchByEmail(email);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to search participants by email.", exception);
            throw new ParticipantDataException("Could not search participants.", exception);
        }
    }

    public List<Participant> searchByPhone(String phone) {
        try {
            return participantDao.searchByPhone(phone);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to search participants by phone.", exception);
            throw new ParticipantDataException("Could not search participants.", exception);
        }
    }

    public List<Participant> searchByCompany(String company) {
        try {
            return participantDao.searchByCompany(company);
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to search participants by company.", exception);
            throw new ParticipantDataException("Could not search participants.", exception);
        }
    }

    public List<Participant> listActiveParticipants() {
        try {
            return participantDao.listActive();
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to list active participants.", exception);
            throw new ParticipantDataException("Could not list participants.", exception);
        }
    }

    public long countActiveParticipants() {
        try {
            return participantDao.countActive();
        } catch (SQLException exception) {
            LOGGER.log(Level.SEVERE, "Unable to count active participants.", exception);
            throw new ParticipantDataException("Could not count participants.", exception);
        }
    }

    private ParticipantOperationResult duplicateResult(
            SQLException exception, Participant participant, Long excludedId, String operation) {
        if (!isConstraintViolation(exception)) {
            return null;
        }
        try {
            Map<String, String> errors = new LinkedHashMap<>();
            addDuplicateErrors(participant, excludedId, errors);
            return errors.isEmpty() ? null : ParticipantOperationResult.invalid(errors);
        } catch (SQLException checkException) {
            exception.addSuppressed(checkException);
            LOGGER.log(Level.SEVERE, "Unable to check participant duplicates after " + operation
                    + " constraint violation.", exception);
            throw new ParticipantDataException("Could not " + operation + " the participant.", exception);
        }
    }

    private void addDuplicateErrors(Participant participant, Long excludedId,
                                   Map<String, String> errors) throws SQLException {
        if (participantDao.emailExists(participant.email(), excludedId)) {
            errors.put("email", "This e-mail address is already in use.");
        }
        if (participantDao.phoneExists(participant.phone(), excludedId)) {
            errors.put("phone", "This phone number is already in use.");
        }
    }

    private static Map<String, String> validate(Participant participant) {
        Map<String, String> errors = new LinkedHashMap<>();
        String firstName = trim(participant.firstName());
        String lastName = trim(participant.lastName());
        String email = trim(participant.email());
        String phone = normalizePhone(participant.phone());
        String role = optional(participant.role());
        String company = optional(participant.company());
        String notes = optional(participant.notes());

        validateName("firstName", "First name", firstName, errors);
        validateName("lastName", "Last name", lastName, errors);

        if (email.isEmpty()) {
            errors.put("email", "E-mail is required.");
        } else if (length(email) > 150) {
            errors.put("email", "E-mail must not exceed 150 characters.");
        } else if (!EMAIL_PATTERN.matcher(email).matches()) {
            errors.put("email", "Enter a valid e-mail address.");
        }

        if (phone.isEmpty()) {
            errors.put("phone", "Phone number is required.");
        } else if (phone.length() > 20) {
            errors.put("phone", "Phone number must not exceed 20 characters.");
        } else if (!PHONE_PATTERN.matcher(phone).matches()) {
            errors.put("phone", "Enter a valid Algerian mobile number.");
        }

        validateOptionalLength("role", "Role", role, 80, errors);
        validateOptionalLength("company", "Company", company, 120, errors);
        if (notes != null && notes.getBytes(StandardCharsets.UTF_8).length > MAX_NOTES_BYTES) {
            errors.put("notes", "Notes must not exceed the database text limit.");
        }
        return errors;
    }

    private static void validateName(String key, String label, String value,
                                     Map<String, String> errors) {
        if (value.isEmpty()) {
            errors.put(key, label + " is required.");
        } else if (length(value) > 80) {
            errors.put(key, label + " must not exceed 80 characters.");
        } else if (!NAME_PATTERN.matcher(value).matches()) {
            errors.put(key, label + " may contain only letters, spaces, hyphens, and apostrophes.");
        }
    }

    private static void validateOptionalLength(String key, String label, String value, int maxLength,
                                               Map<String, String> errors) {
        if (value != null && length(value) > maxLength) {
            errors.put(key, label + " must not exceed " + maxLength + " characters.");
        }
    }

    private static Participant normalize(Participant participant) {
        return new Participant(
                participant.id(),
                trim(participant.firstName()),
                trim(participant.lastName()),
                trim(participant.email()),
                normalizePhone(participant.phone()),
                optional(participant.role()),
                optional(participant.company()),
                optional(participant.notes()),
                participant.archived(),
                participant.createdAt(),
                participant.updatedAt());
    }

    private static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    private static String optional(String value) {
        String trimmed = trim(value);
        return trimmed.isEmpty() ? null : trimmed;
    }

    private static String normalizePhone(String phone) {
        return trim(phone).replace(" ", "").replace("-", "");
    }

    private static int length(String value) {
        return value.codePointCount(0, value.length());
    }

    private static boolean isConstraintViolation(SQLException exception) {
        for (SQLException current = exception; current != null; current = current.getNextException()) {
            if (current instanceof SQLIntegrityConstraintViolationException
                    || current.getErrorCode() == 1062
                    || current.getSQLState() != null && current.getSQLState().startsWith("23")) {
                return true;
            }
        }
        return false;
    }

    private static ParticipantOperationResult invalid(String field, String message) {
        return ParticipantOperationResult.invalid(Map.of(field, message));
    }
}
