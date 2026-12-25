package com.alm.ui.faculty;

public class StudentAttRow {
    private final String studentId, regNo, name;
    private String status;
    public StudentAttRow(String r, String n, String s) { this(r, r, n, s); }
    public StudentAttRow(String sid, String r, String n, String s) {
        studentId=sid; regNo=r; name=n; status=s;
    }
    public String getStudentId()      { return studentId; }
    public String getRegNo()          { return regNo; }
    public String getName()           { return name; }
    public String getStatus()         { return status; }
    public void   setStatus(String s) { status = s; }
}
