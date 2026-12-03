package src.model;

import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

// Stores the details of one completed action recorded by ULIMS.
public class ChangeLogEntry {
    private final String timeStamp;
    private final String memberID;
    private final String action;
    private final String details;
    private static final DateTimeFormatter DISPLAY_TIME =
            DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    public ChangeLogEntry(String timeStamp, String memberID, String action, String details) {
        this.timeStamp = timeStamp;
        this.memberID = memberID;
        this.action = action;
        this.details = details;
    }

    public String getTimeStamp() { return timeStamp; }
    public String getMemberID() { return memberID; }
    public String getAction() { return action; }
    public String getDetails() { return details; }

    //Keep CSV records unchanged, including full timestamp precision and timezone.
    public String toCsvLine() {
        return csv(timeStamp) + "," + csv(memberID) + "," + csv(action) + "," + csv(details);
    }

    private String csv(String value) {
        String safe = value == null ? "" : value.replace("\r", " ").replace("\n", " ");
        return "\"" + safe.replace("\"", "\"\"") + "\"";
    }

    @Override
    public String toString() {
        String displayTime = timeStamp;
        try {
            displayTime = OffsetDateTime.parse(timeStamp).format(DISPLAY_TIME);
        } catch(DateTimeParseException | NullPointerException ex) {
            //Legacy or malformed timestamps remain visible without losing information.
        }
        return displayTime + " | " + memberID + " | " + action + " | " + details;
    }
}
