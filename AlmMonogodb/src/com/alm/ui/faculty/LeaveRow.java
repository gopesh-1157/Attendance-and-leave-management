package com.alm.ui.faculty;

import javafx.scene.control.Button;

public class LeaveRow {
    private final String leaveId, userId, leaveType, fromDate, toDate, days, reason, status;
    private final Button action;
    
    public LeaveRow(String id, String u, String lt, String f, String t,
                    String d, String r, String s, Runnable onViewAction) {
        leaveId=id; userId=u; leaveType=lt; fromDate=f; toDate=t;
        days=d; reason=r; status=s; 
        this.action = new Button("👁 View");
        this.action.setStyle("-fx-background-color:#3b82f6;-fx-text-fill:white;-fx-font-weight:bold;-fx-padding:4 8;-fx-background-radius:4;-fx-cursor:hand;");
        this.action.setOnAction(e -> onViewAction.run());
    }
    
    public String getLeaveId()   { return leaveId; }
    public String getUserId()    { return userId; }
    public String getLeaveType() { return leaveType; }
    public String getFromDate()  { return fromDate; }
    public String getToDate()    { return toDate; }
    public String getDays()      { return days; }
    public String getReason()    { return reason; }
    public String getStatus()    { return status; }
    public Button getAction()    { return action; }
}

