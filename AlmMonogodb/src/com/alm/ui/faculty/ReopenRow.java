package com.alm.ui.faculty;

public class ReopenRow {
    private final String subjectId, examTypeId, section, reopenReason;
    public ReopenRow(String s, String e, String sec, String r) {
        subjectId=s; examTypeId=e; section=sec; reopenReason=r; }
    public String getSubjectId()    { return subjectId; }
    public String getExamTypeId()   { return examTypeId; }
    public String getSection()      { return section; }
    public String getReopenReason() { return reopenReason; }
}
