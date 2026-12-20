package com.opticareer.app.modules.identity.domain;

import static org.assertj.core.api.Assertions.*;

import com.opticareer.app.shared.error.DomainException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class IdentityPolicyTest {

  @Test
  @DisplayName("Rejects null, too short, and oversized UTF-8 passwords")
  void rejectsInvalidLength() {
    assertThatThrownBy(() -> PasswordPolicy.validate(null))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("at least 12 characters");

    assertThatThrownBy(() -> PasswordPolicy.validate("Short1!"))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("at least 12 characters");

    // 25 4-byte emoji chars = 100 bytes > 72 bytes
    assertThatThrownBy(() -> PasswordPolicy.validate("😀".repeat(25)))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("at most 72 UTF-8 bytes");
  }

  @Test
  @DisplayName("Rejects predictable passwords and passwords with low character diversity")
  void rejectsPredictablePasswords() {
    assertThatThrownBy(() -> PasswordPolicy.validate("password1234"))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("less predictable");

    assertThatThrownBy(() -> PasswordPolicy.validate("password12345"))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("less predictable");

    assertThatThrownBy(() -> PasswordPolicy.validate("123456789012"))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("less predictable");

    assertThatThrownBy(() -> PasswordPolicy.validate("aaaaaaaaaaaa"))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("less predictable");
  }

  @Test
  @DisplayName("Accepts secure production-grade passwords")
  void acceptsSecurePasswords() {
    assertThatCode(() -> PasswordPolicy.validate("CorrectHorseBatteryStaple123!"))
        .doesNotThrowAnyException();

    assertThatCode(() -> PasswordPolicy.validate("A long correct horse battery staple"))
        .doesNotThrowAnyException();

    assertThatCode(() -> PasswordPolicy.validate("MyStrongPass9!", "jane@example.com", "Jane Doe"))
        .doesNotThrowAnyException();
  }

  @Test
  @DisplayName("Rejects weak complexity, repeated runs, common roots, and personal info in passwords")
  void rejectsWeakComplexityAndPersonalInfo() {
    assertThatThrownBy(() -> PasswordPolicy.validate("Abcdefghijkl"))
        .isInstanceOf(DomainException.class);

    assertThatThrownBy(() -> PasswordPolicy.validate("Tricky1111!xy"))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("4 or more times");

    assertThatThrownBy(() -> PasswordPolicy.validate("MyPassword99!"))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("less predictable");

    assertThatThrownBy(() -> PasswordPolicy.validate("Sahadat99!Xyz", "sahadat@gmail.com", "Sahadat Hossain"))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("email username");

    assertThatThrownBy(() -> PasswordPolicy.validate("Hossain99!Xyz", "dev@example.com", "Sahadat Hossain"))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("name");

    assertThatThrownBy(() -> PasswordPolicy.validate("   short   "))
        .isInstanceOf(DomainException.class);

    assertThatThrownBy(() -> PasswordPolicy.validate("ValidPass9!\nExtra"))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("control characters");
  }

  @Test
  @DisplayName("EmailPolicy strictly validates RFC-style emails and rejects malformed or disposable domains")
  void validatesEmailsStrictly() {
    assertThat(EmailPolicy.normalizeAndValidate("  Sahadat.Hossain+dev@Gmail.COM  "))
        .isEqualTo("sahadat.hossain+dev@gmail.com");
    assertThat(EmailPolicy.isValid("candidate@example.co.uk")).isTrue();
    assertThat(EmailPolicy.isValid("first.last@sub.domain.org")).isTrue();

    assertThat(EmailPolicy.isValid("user@localhost")).isFalse();
    assertThat(EmailPolicy.isValid("user@domain")).isFalse();
    assertThat(EmailPolicy.isValid("user@domain.c")).isFalse();
    assertThat(EmailPolicy.isValid("user@domain.123")).isFalse();
    assertThat(EmailPolicy.isValid("user..name@gmail.com")).isFalse();
    assertThat(EmailPolicy.isValid(".user@gmail.com")).isFalse();
    assertThat(EmailPolicy.isValid("user.@gmail.com")).isFalse();
    assertThat(EmailPolicy.isValid("user@-domain.com")).isFalse();
    assertThat(EmailPolicy.isValid("user@domain-.com")).isFalse();
    assertThat(EmailPolicy.isValid("user name@gmail.com")).isFalse();
    assertThat(EmailPolicy.isValid("user@@gmail.com")).isFalse();

    assertThatThrownBy(() -> EmailPolicy.rejectDisposable("spammer@mailinator.com".replace("mailinator", "yopmail")))
        .isInstanceOf(DomainException.class)
        .hasMessageContaining("Disposable");
    assertThatCode(() -> EmailPolicy.rejectDisposable("candidate@example.com"))
        .doesNotThrowAnyException();
  }
}
