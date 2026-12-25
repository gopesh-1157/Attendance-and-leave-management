package com.alm.model;
 
import org.bson.types.ObjectId;
import java.time.LocalDate;
 
public class Attendance {
    private ObjectId  id;
    private String    studentId;   // User ObjectId as String
    private String    subjectId;
    private LocalDate date;
    private String    status;      // PRESENT | ABSENT | LATE | OD | LEAVE
    private String    markedBy;    // Faculty userId
 
    public Attendance() {}
 
    public ObjectId  getId()                      { return id; }
    public void      setId(ObjectId id)           { this.id = id; }
    public String    getStudentId()               { return studentId; }
    public void      setStudentId(String s)       { this.studentId = s; }
    public String    getSubjectId()               { return subjectId; }
    public void      setSubjectId(String s)       { this.subjectId = s; }
    public LocalDate getDate()                    { return date; }
    public void      setDate(LocalDate d)         { this.date = d; }
    public String    getStatus()                  { return status; }
    public void      setStatus(String s)          { this.status = s; }
    public String    getMarkedBy()                { return markedBy; }
    public void      setMarkedBy(String s)        { this.markedBy = s; }
}
 
 