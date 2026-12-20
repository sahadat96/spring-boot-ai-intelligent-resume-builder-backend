package com.opticareer.app.modules.analysis.scoring;

import com.opticareer.app.modules.analysis.domain.*;
import java.util.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class ResumeScoreEngineTest {

    private ResumeScoreEngine engine;

    @BeforeEach
    void setUp() {
        engine = new ResumeScoreEngine(
            new AtsScoreCalculator(),
            new ContentScoreCalculator(),
            new FormattingScoreCalculator()
        );
    }

    @Test
    void analyze_producesCompleteBreakdownKeywordsAndMissingJdKeywords() {
        String text = """
            Jane Smith
            jane@example.com | (555) 987-6543 | github.com/janesmith

            SUMMARY
            Experienced full-stack developer with 4+ years building resilient APIs and React frontends for high-growth SaaS products.

            EXPERIENCE
            Lead Developer | BigCo | Mar 2021 - Present
            - Led development of customer portal serving 100K monthly active users
            - Increased automated test coverage from 45% to 92% across 3 microservices
            - Managed team of 4 developers using Agile methodology to ship 12 features

            Developer | SmallCo | Jan 2019 - Feb 2021
            - Built responsive web applications using React and TypeScript
            - Automated deployment pipeline reducing release cycle from 7 days to 1 day

            EDUCATION
            Master of Science in Software Engineering | Stanford | May 2018

            SKILLS
            React, TypeScript, Node.js, Python, Docker, PostgreSQL, MongoDB, Git, CI/CD, REST API
            """;

        Map<ResumeSection, String> sections = new LinkedHashMap<>();
        sections.put(ResumeSection.CONTACT, "Jane Smith\njane@example.com | (555) 987-6543");
        sections.put(ResumeSection.SUMMARY, "Experienced full-stack developer with 4+ years building resilient APIs and React frontends.");
        sections.put(ResumeSection.EXPERIENCE, "Lead Developer | BigCo | Mar 2021 - Present\nDeveloper | SmallCo | Jan 2019 - Feb 2021");
        sections.put(ResumeSection.EDUCATION, "Master of Science in Software Engineering | Stanford | May 2018");
        sections.put(ResumeSection.SKILLS, "React, TypeScript, Node.js, Python, Docker, PostgreSQL, MongoDB, Git, CI/CD, REST API");

        List<String> bullets = List.of(
            "Led development of customer portal serving 100K monthly active users",
            "Increased automated test coverage from 45% to 92% across 3 microservices",
            "Managed team of 4 developers using Agile methodology to ship 12 features",
            "Built responsive web applications using React and TypeScript",
            "Automated deployment pipeline reducing release cycle from 7 days to 1 day"
        );

        ParsedDocument doc = new ParsedDocument(text, sections, bullets, 1, false, "2.0.0", 30);
        AnalysisResult result = engine.analyze(
            doc,
            "Senior Platform Engineer",
            "Required: React, TypeScript, Kubernetes, Terraform, AWS, Kafka"
        );

        assertThat(result.overallScore()).isBetween(60, 100);
        assertThat(result.jdMatchScore()).isNotNull().isBetween(0, 100);
        assertThat(result.keywords()).contains("React", "TypeScript");
        assertThat(result.missingKeywords()).contains("Kubernetes", "Terraform", "AWS", "Kafka");
        assertThat(result.strengths()).isNotEmpty();
        assertThat(result.areasToImprove()).isNotEmpty();
    }

    @Test
    void analyze_overallScoreMatchesWeightedFormulaWithoutJd() {
        ParsedDocument doc = new ParsedDocument("test@test.com 555-123-4567", Map.of(), List.of(), 1, false, "2.0.0", 10);
        AnalysisResult result = engine.analyze(doc);

        int expected = (int) Math.round(
            result.atsScore() * 0.35
            + result.contentScore() * 0.35
            + result.formattingScore() * 0.30
        );

        assertThat(result.jdMatchScore()).isNull();
        assertThat(result.overallScore()).isCloseTo(expected, within(1));
    }

    @Test
    void analyze_setsPassedFalseWhenActionVerbsAndMeasurableResultsAreBelowHalfThreshold() {
        List<String> weakBullets = Collections.nCopies(10, "daily tasks and general office duties without numbers");
        Map<ResumeSection, String> sections = Map.of(
            ResumeSection.EDUCATION, "Bachelor of Science in Computer Science, Example University, 2022",
            ResumeSection.SKILLS, "Java, SQL, Git, Linux"
        );
        String text = "• Education\n" + sections.get(ResumeSection.EDUCATION)
            + "\n• Skills\n" + sections.get(ResumeSection.SKILLS)
            + "\n" + String.join("\n", weakBullets);

        ParsedDocument doc = new ParsedDocument(text, sections, weakBullets, 1, false, "2.0.0", 10);
        AnalysisResult result = engine.analyze(doc);

        ScoreDetail actionVerbs = result.contentBreakdown().details().stream()
            .filter(d -> "ACTION_VERBS".equals(d.rule()))
            .findFirst()
            .orElseThrow();
        ScoreDetail measurableResults = result.contentBreakdown().details().stream()
            .filter(d -> "MEASURABLE_RESULTS".equals(d.rule()))
            .findFirst()
            .orElseThrow();
        ScoreDetail education = result.contentBreakdown().details().stream()
            .filter(d -> "EDUCATION".equals(d.rule()))
            .findFirst()
            .orElseThrow();
        ScoreDetail skillsFormat = result.formattingBreakdown().details().stream()
            .filter(d -> "SKILLS_FORMAT".equals(d.rule()))
            .findFirst()
            .orElseThrow();

        assertThat(actionVerbs.pointsEarned()).isEqualTo(2);
        assertThat(actionVerbs.pointsMax()).isEqualTo(25);
        assertThat(actionVerbs.passed()).isFalse();

        assertThat(measurableResults.pointsEarned()).isEqualTo(3);
        assertThat(measurableResults.pointsMax()).isEqualTo(25);
        assertThat(measurableResults.passed()).isFalse();

        assertThat(education.pointsEarned()).isEqualTo(10);
        assertThat(education.passed()).isTrue();

        assertThat(skillsFormat.pointsEarned()).isEqualTo(15);
        assertThat(skillsFormat.passed()).isTrue();
    }

    @Test
    void scoreDetailPartial_usesHalfThresholdForPassedFlag() {
        assertThat(ScoreDetail.partial("R", "desc", 0, 10).passed()).isFalse();
        assertThat(ScoreDetail.partial("R", "desc", 4, 10).passed()).isFalse();
        assertThat(ScoreDetail.partial("R", "desc", 12, 25).passed()).isFalse();
        assertThat(ScoreDetail.partial("R", "desc", 5, 10).passed()).isTrue();
        assertThat(ScoreDetail.partial("R", "desc", 13, 25).passed()).isTrue();
        assertThat(ScoreDetail.partial("R", "desc", 1, 0).passed()).isFalse();
    }

    @Test
    void analyze_keepsAtsContentAndFormattingScoresInvariantWhenTargetRoleAndJdProvided() {
        String text = """
            John Doe
            john@example.com | (555) 123-4567 | github.com/johndoe

            SUMMARY
            Software engineer building web services and APIs.

            EXPERIENCE
            Developer | Acme | Jan 2022 - Present
            - Daily tasks for internal web portal maintenance
            - Worked on database support and testing fixes

            EDUCATION
            Bachelor of Science in Computer Science | State U | 2021

            SKILLS
            Java, SQL, Git, Docker
            """;
        Map<ResumeSection, String> sections = new LinkedHashMap<>();
        sections.put(ResumeSection.CONTACT, "John Doe\njohn@example.com | (555) 123-4567");
        sections.put(ResumeSection.SUMMARY, "Software engineer building web services and APIs.");
        sections.put(ResumeSection.EXPERIENCE, "Developer | Acme | Jan 2022 - Present");
        sections.put(ResumeSection.EDUCATION, "Bachelor of Science in Computer Science | State U | 2021");
        sections.put(ResumeSection.SKILLS, "Java, SQL, Git, Docker");
        List<String> bullets = List.of(
            "Daily tasks for internal web portal maintenance",
            "Worked on database support and testing fixes"
        );
        ParsedDocument doc = new ParsedDocument(text, sections, bullets, 1, false, "2.0.0", 20);

        AnalysisResult baseline = engine.analyze(doc);
        AnalysisResult withJd = engine.analyze(
            doc,
            "Senior Cloud DevOps Engineer",
            "AWS, Kubernetes, Terraform, Helm, ArgoCD, Prometheus, Grafana, CI/CD, Linux, Bash"
        );

        assertThat(withJd.atsScore()).isEqualTo(baseline.atsScore());
        assertThat(withJd.contentScore()).isEqualTo(baseline.contentScore());
        assertThat(withJd.formattingScore()).isEqualTo(baseline.formattingScore());
        assertThat(withJd.atsBreakdown()).isEqualTo(baseline.atsBreakdown());
        assertThat(withJd.contentBreakdown()).isEqualTo(baseline.contentBreakdown());
        assertThat(withJd.formattingBreakdown()).isEqualTo(baseline.formattingBreakdown());
        assertThat(withJd.jdMatchScore()).isNotNull();

        int expectedWithJd = (int) Math.round(
            (baseline.atsScore() * 0.35 + baseline.contentScore() * 0.35 + baseline.formattingScore() * 0.30) * 0.85
                + withJd.jdMatchScore() * 0.15
        );
        assertThat(withJd.overallScore()).isEqualTo(expectedWithJd);
    }
}
