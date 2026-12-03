package ua.cdu.edu.fotius.fspm.valorant.analytics.application;

// помилки не про бізнес-правила: сусідній сервіс не відповів або БД впала
public class MatchSubmissionException extends RuntimeException {
    public static final String ROSTER_NOT_FOUND = "ROSTER_NOT_FOUND";
    public static final String ROSTER_CHECK_FAILED = "ROSTER_CHECK_FAILED";
    public static final String ROSTER_ARCHIVE_FAILED = "ROSTER_ARCHIVE_FAILED";
    public static final String MATCH_ALREADY_SUBMITTED = "MATCH_ALREADY_SUBMITTED";
    public static final String MATCH_PERSISTENCE_FAILED = "MATCH_PERSISTENCE_FAILED";

    private final String code;

    public MatchSubmissionException(String code, String message) {
        super(message);
        this.code = code;
    }

    public String getCode() {
        return code;
    }
}
