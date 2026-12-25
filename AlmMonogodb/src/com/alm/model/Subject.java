package com.alm.model;
import org.bson.types.ObjectId;
public class Subject {
    private ObjectId id;
    private String   name;
    private String   code;
    private String   departmentId;
    private int      semester;
    private int      credits;
    private String   type;    // THEORY | LAB
    private String   facultyId;
 
    public Subject() {}
 
    public ObjectId getId()                       { return id; }
    public void     setId(ObjectId id)            { this.id = id; }
    public String   getName()                     { return name; }
    public void     setName(String s)             { this.name = s; }
    public String   getCode()                     { return code; }
    public void     setCode(String s)             { this.code = s; }
    public String   getDepartmentId()             { return departmentId; }
    public void     setDepartmentId(String s)     { this.departmentId = s; }
    public int      getSemester()                 { return semester; }
    public void     setSemester(int i)            { this.semester = i; }
    public int      getCredits()                  { return credits; }
    public void     setCredits(int i)             { this.credits = i; }
    public String   getType()                     { return type; }
    public void     setType(String s)             { this.type = s; }
    public String   getFacultyId()                { return facultyId; }
    public void     setFacultyId(String s)        { this.facultyId = s; }
}
 