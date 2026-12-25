package com.alm.model;

import org.bson.types.ObjectId;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Represents a leave application raised by a faculty member or student.
 *
 * ── Leave types ────────────────────────────────────────────────────────────
 *  SICK       — Medical / health-related absence (may need a doctor's note)
 *  CASUAL     — Personal errands; typically limited to 2–3 days at a stretch
 *  EARNED     — Accumulated leave balance (faculty only)
 *  PERSONAL   — Family events, travel, etc.
 *  EMERGENCY  — Immediate family emergency; can be applied retrospectively
 *  OD         — On-Duty leave (attending conference, seminar, inter-college event)
 *
 * ── Approval flow ─────────────────────────────────────────────────────────
 *  PENDING → APPROVED  (by HOD or Admin)
 *  PENDING → REJECTED  (by HOD or Admin, with mandatory remarks)
 *  PENDING → CANCELLED (by the requester themselves, before approval)
 *  APPROVED → CANCELLED (requester cancels, if institution policy allows it)
 */
public class LeaveRequest {

    // ── Leave type constants ──────────────────────────────────────────────────
    public static final String TYPE_SICK      = "SICK";
    public static final String TYPE_CASUAL    = "CASUAL";
    public static final String TYPE_EARNED    = "EARNED";
    public static final String TYPE_PERSONAL  = "PERSONAL";
    public static final String TYPE_EMERGENCY = "EMERGENCY";
    public static final String TYPE_OD        = "OD";

    // ── Status constants ──────────────────────────────────────────────────────
    public static final String STATUS_PENDING   = "PENDING";
    public static final String STATUS_INCHARGE_APPROVED = "INCHARGE_APPROVED";
    public static final String STATUS_ADVISOR_APPROVED = "ADVISOR_APPROVED";
    public static final String STATUS_APPROVED  = "APPROVED";
    public static final String STATUS_REJECTED  = "REJECTED";
    public static final String STATUS_CANCELLED = "CANCELLED";

    // ── Fields ────────────────────────────────────────────────────────────────
    private ObjectId  id;
    private String    userId;        // who is applying (faculty or student)
    private String    userRole;      // "FACULTY" | "STUDENT" — determines approval chain
    private String    leaveType;     // one of TYPE_* constants
    private LocalDate fromDate;
    private LocalDate toDate;
    private String    reason;
    private String    documentUrl;   // optional: doctor's note, event invite, etc.
    private String    eventInchargeId; // OD only: userId of the event incharge faculty
    private String    periods;       // period-level leave: comma-separated e.g. "H1,H2" — null means full day

    // ── Approval ──────────────────────────────────────────────────────────────
    private String    status;        // one of STATUS_* constants
    private String    approvedBy;    // userId of the approver (HOD or Admin)
    private String    remarks;       // approver's note (mandatory on REJECTED)
    private long      appliedAt;     // epoch ms — when the request was created
    private Long      actionAt;      // epoch ms — when the status was last changed

    // ── Constructors ──────────────────────────────────────────────────────────

    public LeaveRequest() {}

    /**
     * Convenience constructor for submitting a new leave request.
     */
    public LeaveRequest(String userId, String userRole, String leaveType,
                        LocalDate fromDate, LocalDate toDate, String reason) {
        this.userId    = userId;
        this.userRole  = userRole;
        this.leaveType = leaveType;
        this.fromDate  = fromDate;
        this.toDate    = toDate;
        this.reason    = reason;
        this.status    = STATUS_PENDING;
        this.appliedAt = System.currentTimeMillis();
    }

    // ── Business helpers ──────────────────────────────────────────────────────

    /**
     * Returns the number of calendar days covered by this leave request (inclusive).
     * e.g. fromDate = 5th, toDate = 7th → 3 days.
     */
    public long getDurationDays() {
        if (fromDate == null || toDate == null) return 0;
        return ChronoUnit.DAYS.between(fromDate, toDate) + 1;
    }

    /**
     * Validates that the request is well-formed before saving.
     */
    public void validate() {
        if (userId == null || userId.isBlank())
            throw new IllegalArgumentException("userId is required");
        if (leaveType == null || leaveType.isBlank())
            throw new IllegalArgumentException("leaveType is required");
        if (fromDate == null)
            throw new IllegalArgumentException("fromDate is required");
        if (toDate == null)
            throw new IllegalArgumentException("toDate is required");
        if (toDate.isBefore(fromDate))
            throw new IllegalArgumentException("toDate cannot be before fromDate");
        if (reason == null || reason.isBlank())
            throw new IllegalArgumentException("reason is required");
        if (getDurationDays() > 30)
            throw new IllegalArgumentException("Single leave request cannot exceed 30 days");
    }

    /** Approve this leave request (any valid transition). */
    public void approve(String byUserId, String approverRemarks) {
        if (!STATUS_PENDING.equals(status) && !STATUS_INCHARGE_APPROVED.equals(status)
                && !STATUS_ADVISOR_APPROVED.equals(status))
            throw new IllegalStateException("Cannot approve request in status: " + status);
        this.status     = STATUS_APPROVED;
        this.approvedBy = byUserId;
        this.remarks    = approverRemarks;
        this.actionAt   = System.currentTimeMillis();
    }

    /** Reject this leave request. Remarks are mandatory on rejection. */
    public void reject(String byUserId, String approverRemarks) {
        if (!STATUS_PENDING.equals(status))
            throw new IllegalStateException("Only PENDING requests can be rejected. Current: " + status);
        if (approverRemarks == null || approverRemarks.isBlank())
            throw new IllegalArgumentException("Rejection remarks are mandatory");
        this.status     = STATUS_REJECTED;
        this.approvedBy = byUserId;
        this.remarks    = approverRemarks;
        this.actionAt   = System.currentTimeMillis();
    }

    /** Cancel by the requester themselves (before or after approval, per policy). */
    public void cancel() {
        if (STATUS_REJECTED.equals(status) || STATUS_CANCELLED.equals(status))
            throw new IllegalStateException("Cannot cancel a request that is already " + status);
        this.status   = STATUS_CANCELLED;
        this.actionAt = System.currentTimeMillis();
    }

    /** Returns true if this leave overlaps with the given date range. */
    public boolean overlapsWith(LocalDate otherFrom, LocalDate otherTo) {
        return !toDate.isBefore(otherFrom) && !fromDate.isAfter(otherTo);
    }

    // ── Getters / Setters ─────────────────────────────────────────────────────

    public ObjectId  getId()                          { return id; }
    public void      setId(ObjectId id)               { this.id = id; }

    public String    getUserId()                      { return userId; }
    public void      setUserId(String s)              { this.userId = s; }

    public String    getUserRole()                    { return userRole; }
    public void      setUserRole(String s)            { this.userRole = s; }

    public String    getLeaveType()                   { return leaveType; }
    public void      setLeaveType(String s)           { this.leaveType = s; }

    public LocalDate getFromDate()                    { return fromDate; }
    public void      setFromDate(LocalDate d)         { this.fromDate = d; }

    public LocalDate getToDate()                      { return toDate; }
    public void      setToDate(LocalDate d)           { this.toDate = d; }

    public String    getReason()                      { return reason; }
    public void      setReason(String s)              { this.reason = s; }

    public String    getDocumentUrl()                 { return documentUrl; }
    public void      setDocumentUrl(String s)         { this.documentUrl = s; }

    public String    getPeriods()                     { return periods; }
    public void      setPeriods(String s)             { this.periods = s; }

    public String    getEventInchargeId()             { return eventInchargeId; }
    public void      setEventInchargeId(String s)     { this.eventInchargeId = s; }

    public String    getStatus()                      { return status; }
    public void      setStatus(String s)              { this.status = s; }

    public String    getApprovedBy()                  { return approvedBy; }
    public void      setApprovedBy(String s)          { this.approvedBy = s; }

    public String    getRemarks()                     { return remarks; }
    public void      setRemarks(String s)             { this.remarks = s; }

    public long      getAppliedAt()                   { return appliedAt; }
    public void      setAppliedAt(long t)             { this.appliedAt = t; }

    public Long      getActionAt()                    { return actionAt; }
    public void      setActionAt(Long t)              { this.actionAt = t; }

    @Override
    public String toString() {
        return String.format(
            "LeaveRequest{user='%s', type='%s', from=%s, to=%s, days=%d, periods=%s, status='%s'}",
            userId, leaveType, fromDate, toDate, getDurationDays(), periods, status);
    }
}