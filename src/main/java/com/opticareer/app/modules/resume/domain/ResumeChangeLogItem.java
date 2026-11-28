package com.opticareer.app.modules.resume.domain;

/**
 * Transparent audit record explaining a change performed during Quick Tailor
 * or AI enhancement without fabricating candidate experience.
 */
public record ResumeChangeLogItem(
    String category,
    String title,
    String description,
    String beforeSnippet,
    String afterSnippet
) {}
