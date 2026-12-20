package com.opticareer.app.modules.identity.api;

import com.opticareer.app.modules.identity.domain.EmailPolicy;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;

public class StrictEmailValidator implements ConstraintValidator<StrictEmail, String> {
  @Override
  public boolean isValid(String value, ConstraintValidatorContext context) {
    // Allow null/blank to be enforced by @NotBlank on required fields (optional fields stay valid when null/blank)
    if (value == null || value.isBlank()) {
      return true;
    }
    return EmailPolicy.isValid(value);
  }
}
