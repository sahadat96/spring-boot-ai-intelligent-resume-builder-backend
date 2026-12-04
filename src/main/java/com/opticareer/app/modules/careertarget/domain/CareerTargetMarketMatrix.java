package com.opticareer.app.modules.careertarget.domain;

import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Market intelligence, salary, demand, competition, H1B/OPT friendliness,
 * and state-level sponsorship demand matrix for career roles.
 */
public final class CareerTargetMarketMatrix {

    private CareerTargetMarketMatrix() {}

    public record StateDemand(
        String state,
        int openRoles,
        int sharePercentage
    ) {}

    public record RoleMarketProfile(
        String roleTitle,
        String summary,
        int salaryMinK,
        String salaryLabel,
        String demandLevel,
        String competitionLevel,
        String growthRate,
        boolean optFriendly,
        String h1bSponsorship,
        List<StateDemand> topStates
    ) {}

    private static final List<StateDemand> CLOUD_TECH_STATES = List.of(
        new StateDemand("California", 4210, 92),
        new StateDemand("Texas", 2940, 76),
        new StateDemand("New York", 2180, 64),
        new StateDemand("Washington", 1760, 56)
    );

    private static final List<StateDemand> DATA_AI_STATES = List.of(
        new StateDemand("California", 4850, 95),
        new StateDemand("New York", 3120, 78),
        new StateDemand("Washington", 2490, 68),
        new StateDemand("Massachusetts", 1940, 58)
    );

    private static final List<StateDemand> GENERAL_TECH_STATES = List.of(
        new StateDemand("California", 3890, 90),
        new StateDemand("Texas", 2680, 72),
        new StateDemand("New York", 2310, 65),
        new StateDemand("Virginia", 1620, 52)
    );

    private static final Map<String, RoleMarketProfile> PROFILES = Map.ofEntries(
        Map.entry("devops engineer", new RoleMarketProfile(
            "DevOps Engineer",
            "Build and automate CI/CD pipelines, manage cloud infrastructure, and keep systems reliable at scale.",
            108, "$108k", "Very High", "High", "+24% / yr", true, "High", CLOUD_TECH_STATES
        )),
        Map.entry("cloud engineer", new RoleMarketProfile(
            "Cloud Engineer",
            "Architect, provision, and secure multi-cloud infrastructure across AWS, Azure, and GCP environments.",
            105, "$105k", "High", "High", "+22% / yr", true, "High", CLOUD_TECH_STATES
        )),
        Map.entry("site reliability engineer", new RoleMarketProfile(
            "Site Reliability Engineer",
            "Ensure production availability, observability, SLOs, and automated incident response for distributed systems.",
            115, "$115k", "High", "High", "+21% / yr", true, "High", CLOUD_TECH_STATES
        )),
        Map.entry("platform engineer", new RoleMarketProfile(
            "Platform Engineer",
            "Design internal developer platforms, GitOps workflows, and self-service Kubernetes infrastructure.",
            118, "$118k", "High", "Medium", "+26% / yr", true, "High", CLOUD_TECH_STATES
        )),
        Map.entry("backend engineer", new RoleMarketProfile(
            "Backend Engineer",
            "Build scalable APIs, distributed services, and high-throughput data persistence layers.",
            110, "$110k", "Very High", "High", "+20% / yr", true, "High", GENERAL_TECH_STATES
        )),
        Map.entry("java / spring boot engineer", new RoleMarketProfile(
            "Java / Spring Boot Engineer",
            "Develop enterprise microservices, REST APIs, and transactional systems in Java and Spring Boot.",
            112, "$112k", "High", "Medium", "+18% / yr", true, "High", GENERAL_TECH_STATES
        )),
        Map.entry("full-stack engineer", new RoleMarketProfile(
            "Full-Stack Engineer",
            "Ship end-to-end web products spanning React/Next.js frontends and cloud-backed APIs.",
            104, "$104k", "Very High", "High", "+19% / yr", true, "Medium", GENERAL_TECH_STATES
        )),
        Map.entry("frontend engineer", new RoleMarketProfile(
            "Frontend Engineer",
            "Craft responsive, accessible, high-performance web interfaces with React and TypeScript.",
            98, "$98k", "High", "High", "+16% / yr", true, "Medium", GENERAL_TECH_STATES
        )),
        Map.entry("python backend engineer", new RoleMarketProfile(
            "Python Backend Engineer",
            "Engineer fast, reliable backend APIs and data-intensive services with Python, FastAPI, or Django.",
            106, "$106k", "High", "Medium", "+21% / yr", true, "High", GENERAL_TECH_STATES
        )),
        Map.entry("software engineer", new RoleMarketProfile(
            "Software Engineer",
            "Design, implement, and test core software systems using strong computer science fundamentals.",
            105, "$105k", "Very High", "High", "+20% / yr", true, "High", GENERAL_TECH_STATES
        )),
        Map.entry("data scientist", new RoleMarketProfile(
            "Data Scientist",
            "Turn complex datasets into predictive models, experiments, and actionable product insights.",
            116, "$116k", "High", "High", "+25% / yr", true, "High", DATA_AI_STATES
        )),
        Map.entry("machine learning engineer", new RoleMarketProfile(
            "Machine Learning Engineer",
            "Train, optimize, and deploy production machine learning models and MLOps pipelines.",
            126, "$126k", "Very High", "Medium", "+31% / yr", true, "High", DATA_AI_STATES
        )),
        Map.entry("ai / llm engineer", new RoleMarketProfile(
            "AI / LLM Engineer",
            "Build retrieval-augmented generation (RAG), agentic workflows, and LLM-powered applications.",
            132, "$132k", "Very High", "Medium", "+38% / yr", true, "High", DATA_AI_STATES
        )),
        Map.entry("data engineer", new RoleMarketProfile(
            "Data Engineer",
            "Architect reliable ETL/ELT pipelines, streaming ingestion, and cloud data warehouses.",
            114, "$114k", "Very High", "Medium", "+24% / yr", true, "High", DATA_AI_STATES
        )),
        Map.entry("data analyst", new RoleMarketProfile(
            "Data Analyst",
            "Analyze business KPIs, build executive dashboards, and uncover growth opportunities with SQL and BI.",
            85, "$85k", "High", "High", "+18% / yr", true, "Medium", GENERAL_TECH_STATES
        ))
    );

    public static RoleMarketProfile resolve(String roleTitle, String domain) {
        if (roleTitle != null) {
            RoleMarketProfile found = PROFILES.get(roleTitle.toLowerCase(Locale.ROOT).strip());
            if (found != null) return found;
        }
        List<StateDemand> states = switch (domain != null ? domain : "") {
            case "CLOUD_DEVOPS" -> CLOUD_TECH_STATES;
            case "DATA_SCIENCE" -> DATA_AI_STATES;
            default -> GENERAL_TECH_STATES;
        };
        String safeTitle = roleTitle != null && !roleTitle.isBlank() ? roleTitle : "Software Engineer";
        return new RoleMarketProfile(
            safeTitle,
            "Apply your verified technical strengths and project experience toward high-demand " + safeTitle + " roles.",
            100, "$100k", "High", "Medium", "+18% / yr", true, "Medium", states
        );
    }
}
