package com.opticareer.app.modules.identity.domain;

import com.opticareer.app.shared.error.DomainException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/**
 * Production-grade password policy aligned with OWASP ASVS & NIST SP 800-63B:
 * <ul>
 *   <li>Length: 12 characters minimum, 72 UTF-8 bytes maximum (BCrypt safe).</li>
 *   <li>No control characters or whitespace-only padding.</li>
 *   <li>Rejects common/breach-prone passwords, low character diversity, and 4+ repeated characters.</li>
 *   <li>For passwords under 20 characters, requires at least 3 of 4 character classes
 *       (uppercase, lowercase, digit, symbol) and blocks trivial sequential/common roots.</li>
 *   <li>Long passphrases (20+ chars) are permitted without artificial symbol requirements.</li>
 *   <li>Rejects passwords containing the user's email, email username, or full name parts.</li>
 * </ul>
 */
public final class PasswordPolicy {
  private PasswordPolicy() {}

  private static final int MIN_LENGTH = 12;
  private static final int MAX_UTF8_BYTES = 72;
  private static final int PASSPHRASE_LENGTH = 20;

  private static final Set<String> COMMON_PASSWORDS =
      Set.of(
          "password1234",
          "password12345",
          "password1234!",
          "123456789012",
          "1234567890ab",
          "qwerty123456",
          "qwertyuiop12",
          "qwertyuiopas",
          "letmein12345",
          "welcome12345",
          "admin1234567",
          "iloveyou1234",
          "changeme1234",
          "opticareer123",
          "opticareer2026",
          "abc123456789",
          "abcdef123456",
          "p@ssword1234");

  private static final List<String> WEAK_SUBSTRINGS =
      List.of(
          "password",
          "qwerty",
          "asdfgh",
          "zxcvbn",
          "123456",
          "654321",
          "abcdef",
          "letmein",
          "changeme",
          "admin123",
          "opticareer");

  public static void validate(String password) {
    validate(password, null, null);
  }

  public static void validate(String password, String email, String fullName) {
    if (password == null
        || password.length() < MIN_LENGTH
        || password.getBytes(StandardCharsets.UTF_8).length > MAX_UTF8_BYTES) {
      throw DomainException.invalid(
          "Use a password of at least 12 characters and at most 72 UTF-8 bytes.");
    }

    if (password.trim().length() < MIN_LENGTH) {
      throw DomainException.invalid(
          "Password must contain at least 12 non-whitespace characters.");
    }

    for (int i = 0; i < password.length(); i++) {
      char c = password.charAt(i);
      if (c < 0x20 || c == 0x7F) {
        throw DomainException.invalid("Password cannot contain control characters.");
      }
    }

    String normalized = password.toLowerCase(Locale.ROOT);
    if (COMMON_PASSWORDS.contains(normalized) || normalized.chars().distinct().count() < 4) {
      throw DomainException.invalid("Choose a less predictable password.");
    }

    if (hasRepeatedRun(normalized, 4)) {
      throw DomainException.invalid("Avoid repeating the same character 4 or more times in a row.");
    }

    if (password.length() < PASSPHRASE_LENGTH) {
      if (containsWeakRoot(normalized)) {
        throw DomainException.invalid(
            "Choose a less predictable password without common words or sequences.");
      }
      int classes = countCharacterClasses(password);
      if (classes < 3) {
        throw DomainException.invalid(
            "Use at least 3 of: uppercase letters, lowercase letters, numbers, and symbols (or a 20+ character passphrase).");
      }
    }

    rejectPersonalInfo(normalized, email, fullName);
  }

  private static int countCharacterClasses(String password) {
    boolean hasUpper = false;
    boolean hasLower = false;
    boolean hasDigit = false;
    boolean hasSymbol = false;
    for (int i = 0; i < password.length(); i++) {
      char c = password.charAt(i);
      if (Character.isUpperCase(c)) hasUpper = true;
      else if (Character.isLowerCase(c)) hasLower = true;
      else if (Character.isDigit(c)) hasDigit = true;
      else if (!Character.isWhitespace(c)) hasSymbol = true;
    }
    int count = 0;
    if (hasUpper) count++;
    if (hasLower) count++;
    if (hasDigit) count++;
    if (hasSymbol) count++;
    return count;
  }

  private static boolean hasRepeatedRun(String s, int runLength) {
    int currentRun = 1;
    for (int i = 1; i < s.length(); i++) {
      if (s.charAt(i) == s.charAt(i - 1)) {
        currentRun++;
        if (currentRun >= runLength) return true;
      } else {
        currentRun = 1;
      }
    }
    return false;
  }

  private static boolean containsWeakRoot(String normalized) {
    for (String weak : WEAK_SUBSTRINGS) {
      if (normalized.contains(weak)) return true;
    }
    return false;
  }

  private static void rejectPersonalInfo(String normalizedPassword, String email, String fullName) {
    if (email != null && !email.isBlank()) {
      String cleanEmail = email.strip().toLowerCase(Locale.ROOT);
      if (normalizedPassword.contains(cleanEmail)) {
        throw DomainException.invalid("Password cannot contain your email address.");
      }
      int atIdx = cleanEmail.indexOf('@');
      if (atIdx >= 4) {
        String local = cleanEmail.substring(0, atIdx);
        if (normalizedPassword.contains(local)) {
          throw DomainException.invalid("Password cannot contain your email username.");
        }
      }
    }
    if (fullName != null && !fullName.isBlank()) {
      String[] parts = fullName.strip().toLowerCase(Locale.ROOT).split("[^a-z0-9]+");
      for (String part : parts) {
        if (part.length() >= 4 && normalizedPassword.contains(part)) {
          throw DomainException.invalid("Password cannot contain your name.");
        }
      }
    }
  }
}
