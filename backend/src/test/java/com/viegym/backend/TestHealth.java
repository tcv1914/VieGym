package com.viegym.backend;

import java.time.LocalDate;

/** Body JSON cho POST/PUT /api/v1/health/profile (API_specs §3) dùng chung giữa các test không thuộc health. */
public final class TestHealth {
    public static final String PROFILE = "/api/v1/health/profile";

    private TestHealth() {
    }

    /** POST: nam, 170 cm, MODERATE, INTERMEDIATE. */
    public static String create(LocalDate dateOfBirth, String weightKg, String fitnessGoal) {
        return """
            {"dateOfBirth":"%s","gender":"MALE","calculationSex":"MALE","heightCm":170,"currentWeightKg":%s,
             "activityLevel":"MODERATE","fitnessGoal":"%s","trainingExperience":"INTERMEDIATE"}
            """.formatted(dateOfBirth, weightKg, fitnessGoal);
    }

    /** PUT: như {@link #create} nhưng không có cân nặng. */
    public static String update(LocalDate dateOfBirth, String fitnessGoal) {
        return """
            {"dateOfBirth":"%s","gender":"MALE","calculationSex":"MALE","heightCm":170,
             "activityLevel":"MODERATE","fitnessGoal":"%s","trainingExperience":"INTERMEDIATE"}
            """.formatted(dateOfBirth, fitnessGoal);
    }
}
