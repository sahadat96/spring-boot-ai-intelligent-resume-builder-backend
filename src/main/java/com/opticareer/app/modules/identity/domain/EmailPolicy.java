package com.opticareer.app.modules.identity.domain;

import com.opticareer.app.shared.error.DomainException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Production-grade RFC 5321/5322-aware email validator and normalizer.
 * <p>
 * Rejects common malformed addresses that naive {@code @Email} checks allow,
 * including missing TLDs ({@code user@localhost}), 1-char/numeric TLDs,
 * leading/trailing/consecutive dots, invalid domain labels, whitespace, and
 * control characters.
 */
public final class EmailPolicy {

  private EmailPolicy() {}

  private static final int MAX_EMAIL_LENGTH = 254;
  private static final int MAX_LOCAL_LENGTH = 64;
  private static final int MAX_DOMAIN_LENGTH = 253;
  private static final int MAX_LABEL_LENGTH = 63;

  private static final Pattern LOCAL_PART_PATTERN =
      Pattern.compile("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+$");
  private static final Pattern DOMAIN_LABEL_PATTERN =
      Pattern.compile("^[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?$");
  private static final Pattern ALPHA_TLD_PATTERN =
      Pattern.compile("^[A-Za-z]{2,24}$");
  private static final Pattern PUNYCODE_TLD_PATTERN =
      Pattern.compile("^xn--[A-Za-z0-9-]{2,59}$", Pattern.CASE_INSENSITIVE);

  private static final Set<String> DISPOSABLE_DOMAINS =
      Set.of(
          "10minutemail.com",
          "guerrillamail.com",
          "guerrillamailblock.com",
          "sharklasers.com",
          "temp-mail.org",
          "tempmail.com",
          "throwawaymail.com",
          "trashmail.com",
          "yopmail.com",
          "dispostable.com",
          "getnada.com",
          "fakeinbox.com");

  /**
   * Validates and normalizes an email address to trimmed lowercase form.
   *
   * @throws DomainException with {@code VALIDATION_FAILED} if invalid.
   */
  public static String normalizeAndValidate(String email) {
    if (email == null || email.isBlank()) {
      throw DomainException.invalid("Email address is required.");
    }
    String normalized = email.strip().toLowerCase(Locale.ROOT);
    validateFormatOnly(normalized);
    return normalized;
  }

  /**
   * Returns {@code true} if the value passes strict format rules (used by Bean Validation).
   */
  public static boolean isValid(String email) {
    if (email == null || email.isBlank()) {
      return false;
    }
    try {
      validateFormatOnly(email.strip().toLowerCase(Locale.ROOT));
      return true;
    } catch (DomainException ex) {
      return false;
    }
  }

  /**
   * Rejects known throwaway/disposable email domains (recommended on registration).
   */
  public static void rejectDisposable(String normalizedEmail) {
    int atIdx = normalizedEmail.lastIndexOf('@');
    if (atIdx < 0) return;
    String domain = normalizedEmail.substring(atIdx + 1).toLowerCase(Locale.ROOT);
    if (DISPOSABLE_DOMAINS.contains(domain)) {
      throw DomainException.invalid(
          "Disposable email addresses are not allowed. Use a permanent email address.");
    }
  }

  private static void validateFormatOnly(String email) {
    if (email.length() > MAX_EMAIL_LENGTH) {
      throw DomainException.invalid("Email address must not exceed 254 characters.");
    }
    for (int i = 0; i < email.length(); i++) {
      char c = email.charAt(i);
      if (c <= 0x20 || c == 0x7F) {
        throw DomainException.invalid("Enter a valid email address without spaces.");
      }
    }

    int atIdx = email.indexOf('@');
    if (atIdx <= 0 || atIdx != email.lastIndexOf('@') || atIdx == email.length() - 1) {
      throw DomainException.invalid("Enter a valid email address.");
    }

    String local = email.substring(0, atIdx);
    String domain = email.substring(atIdx + 1);

    if (local.getBytes(StandardCharsets.UTF_8).length > MAX_LOCAL_LENGTH
        || local.startsWith(".")
        || local.endsWith(".")
        || local.contains("..")
        || !LOCAL_PART_PATTERN.matcher(local).matches()) {
      throw DomainException.invalid("Enter a valid email address.");
    }

    if (domain.length() < 4
        || domain.length() > MAX_DOMAIN_LENGTH
        || domain.startsWith(".")
        || domain.endsWith(".")
        || domain.contains("..")
        || !domain.contains(".")) {
      throw DomainException.invalid("Enter a valid email domain (for example, name@example.com).");
    }

    String[] labels = domain.split("\\.");
    if (labels.length < 2) {
      throw DomainException.invalid("Enter a valid email domain (for example, name@example.com).");
    }
    for (String label : labels) {
      if (label.isEmpty()
          || label.length() > MAX_LABEL_LENGTH
          || !DOMAIN_LABEL_PATTERN.matcher(label).matches()) {
        throw DomainException.invalid("Enter a valid email domain (for example, name@example.com).");
      }
    }

    String tld = labels[labels.length - 1];
    if (!ALPHA_TLD_PATTERN.matcher(tld).matches() && !PUNYCODE_TLD_PATTERN.matcher(tld).matches()) {
      throw DomainException.invalid("Enter an email address with a valid top-level domain.");
    }
  }
}
