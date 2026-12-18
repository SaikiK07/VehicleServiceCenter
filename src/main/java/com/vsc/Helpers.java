package com.vsc;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Locale;

/**
 * Small shared helpers kept in one place: text checks and money rounding.
 * Kept deliberately boring so every rule is easy to read.
 */
public final class Helpers {

    private Helpers() {
    }

    public static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    public static String trim(String value) {
        return value == null ? null : value.trim();
    }

    public static boolean isValidName(String name) {
        if (isBlank(name)) {
            return false;
        }
        int length = name.trim().length();
        return length >= 2 && length <= 80;
    }

    public static boolean isValidPhone(String phone) {
        if (isBlank(phone)) {
            return false;
        }
        String digits = phone.replaceAll("[^0-9]", "");
        return digits.length() >= 7 && digits.length() <= 15;
    }

    public static boolean isValidRegistrationNo(String regNo) {
        if (isBlank(regNo)) {
            return false;
        }
        String clean = regNo.trim().toUpperCase(Locale.ROOT).replaceAll("\\s+", "");
        return clean.length() >= 4 && clean.length() <= 16;
    }

    public static boolean isValidEmail(String email) {
        if (isBlank(email)) {
            return false;
        }
        String value = email.trim();
        int at = value.indexOf('@');
        int dot = value.lastIndexOf('.');
        return at > 0 && dot > at + 1 && dot < value.length() - 1 && value.indexOf(' ') < 0;
    }

    // ---------- money helpers (BigDecimal, always 2 decimal places) ----------

    public static BigDecimal round2(BigDecimal value) {
        if (value == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return value.setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal addMoney(BigDecimal a, BigDecimal b) {
        return a.add(b).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal subtractMoney(BigDecimal a, BigDecimal b) {
        return a.subtract(b).setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal multiplyMoney(BigDecimal a, BigDecimal b) {
        return a.multiply(b).setScale(2, RoundingMode.HALF_UP);
    }

    public static boolean isNegative(BigDecimal value) {
        return value != null && value.compareTo(BigDecimal.ZERO) < 0;
    }

    // ---------- text search helper ----------

    public static boolean containsIgnoreCase(String value, String needleLowercase) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needleLowercase);
    }
}
