package com.alm.ui.faculty;

public class ReportRow {
    private final String studentId, marks, status, updatedAt;
    public ReportRow(String si, String m, String st, String u) {
        studentId=si; marks=m; status=st; updatedAt=u; }
    public String getStudentId() { return studentId; }
    public String getMarks()     { return marks; }
    public String getStatus()    { return status; }
    public String getUpdatedAt() { return updatedAt; }
}
