package com.serveranticheat.data;

import java.util.UUID;

public final class PlayerRecord {
    public UUID uuid;
    public String lastName = "Unknown";
    public int violations;
    public long bannedUntil;
    public boolean permanentBan;
    public boolean cheaterTag;
    public String lastReason = "";
    public long lastViolationAt;
    public PlayerRecord() {}
    public PlayerRecord(UUID id, String name) { uuid=id; lastName=name; }
    public String tierText() { return violations <= 0 ? "مرحله اول" : violations == 1 ? "مرحله دوم" : violations == 2 ? "مرحله سوم" : "مرحله سوم به بعد"; }
}
