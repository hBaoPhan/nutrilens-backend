package com.nutrilens.common.event;

/**
 * Canonical Apache Kafka topic names shared across AR-NutriLens microservices.
 */
public final class KafkaTopics {

    public static final String MEAL_LOGGED = "nutrilens.meal.logged";
    public static final String WATER_UPDATED = "nutrilens.water.updated";
    public static final String USER_PROFILE_UPDATED = "nutrilens.user.profile-updated";
    public static final String FOOD_CATALOG_CHANGED = "nutrilens.food.catalog-changed";
    public static final String NOTIFICATION_EMAIL = "nutrilens.notification.email";
    public static final String AUTH_AUDIT_LOGGED = "nutrilens.auth.audit-logged";
    public static final String DLT_SUFFIX = ".dlt";

    private KafkaTopics() {
    }
}
