package com.matra.meals;

public class MealSessionNotFoundException extends RuntimeException {

    public MealSessionNotFoundException(String message) {
        super(message);
    }
}
