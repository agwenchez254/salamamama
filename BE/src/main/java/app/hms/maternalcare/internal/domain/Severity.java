package app.hms.maternalcare.internal.domain;

public enum Severity { ROUTINE, URGENT, EMERGENT;
    public boolean atLeast(Severity o) { return ordinal() >= o.ordinal(); } }
