package com.nutrilens.nutrition.entity;

import jakarta.persistence.*;
import lombok.*;

@Entity
@Table(name = "food_allergen_profiles", indexes = {
    @Index(name = "idx_fap_food_code", columnList = "food_code")
})
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FoodAllergenProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "food_code", nullable = false, length = 50)
    private String foodCode;

    @Column(name = "allergen_code", nullable = false, length = 30)
    private String allergenCode;

    /**
     * CONTAINS | HIDDEN_SAUCE | MAY_CONTAIN
     */
    @Column(name = "presence_type", nullable = false, length = 20)
    private String presenceType;

    @Column(name = "ingredient_source", nullable = false, length = 150)
    private String ingredientSource;

    @Column(name = "is_removable", nullable = false)
    @Builder.Default
    private Boolean isRemovable = Boolean.FALSE;
}
