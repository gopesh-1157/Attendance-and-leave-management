package com.alm.ui.faculty;

public class ClassRow {
    private final String period, time, subject, section, sem;
    public ClassRow(String p, String t, String s, String se, String sm) {
        period=p; time=t; subject=s; section=se; sem=sm; }
    public String getPeriod()  { return period; }
    public String getTime()    { return time; }
    public String getSubject() { return subject; }
    public String getSection() { return section; }
    public String getSem()     { return sem; }
}
