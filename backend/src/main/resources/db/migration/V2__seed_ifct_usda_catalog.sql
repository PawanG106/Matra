-- V2: Seed real IFCT / USDA nutritional dataset (47 Indian vegetarian, vegan, and fitness staples)
-- Embedding column is left NULL so local/CI environments work without live OpenAI API keys.

INSERT INTO ingredient_catalog (
    canonical_name,
    dietary_tag,
    default_storage_location,
    storage_state,
    default_shelf_life_days,
    is_high_protein_perishable,
    dry_to_cooked_factor,
    calories_per_100g,
    protein_per_100g,
    carbs_per_100g,
    fats_per_100g,
    embedding
) VALUES
    -- Dairy / Whey (VEG)
    ('Paneer', 'VEG', 'FRIDGE', 'RAW', 5, TRUE, 1.00, 265.00, 18.30, 1.20, 20.80, NULL),
    ('Curd (Dahi)', 'VEG', 'FRIDGE', 'RAW', 5, TRUE, 1.00, 60.00, 3.10, 4.70, 3.30, NULL),
    ('Greek Yogurt', 'VEG', 'FRIDGE', 'RAW', 7, TRUE, 1.00, 59.00, 10.20, 3.60, 0.40, NULL),
    ('Cow Milk (Toned)', 'VEG', 'FRIDGE', 'RAW', 4, FALSE, 1.00, 58.00, 3.20, 4.80, 3.00, NULL),
    ('Whey Protein Isolate', 'VEG', 'PANTRY', 'DRY', 365, FALSE, 1.00, 370.00, 85.00, 3.00, 1.50, NULL),
    ('Butter', 'VEG', 'FRIDGE', 'RAW', 60, FALSE, 1.00, 717.00, 0.90, 0.10, 81.10, NULL),
    ('Ghee', 'VEG', 'PANTRY', 'RAW', 180, FALSE, 1.00, 895.00, 0.00, 0.00, 99.50, NULL),

    -- Vegan Proteins (VEGAN)
    ('Soya Chunks (Dry)', 'VEGAN', 'PANTRY', 'DRY', 365, FALSE, 2.80, 345.00, 52.00, 33.00, 0.50, NULL),
    ('Tofu', 'VEGAN', 'FRIDGE', 'RAW', 5, TRUE, 1.00, 144.00, 15.80, 2.80, 8.70, NULL),
    ('Dry Rajma', 'VEGAN', 'PANTRY', 'DRY', 365, FALSE, 2.50, 333.00, 23.60, 60.00, 0.80, NULL),
    ('Kabuli Chana (Dry)', 'VEGAN', 'PANTRY', 'DRY', 365, FALSE, 2.50, 364.00, 19.30, 60.60, 6.00, NULL),
    ('Kala Chana (Dry)', 'VEGAN', 'PANTRY', 'DRY', 365, FALSE, 2.50, 360.00, 17.10, 60.90, 5.30, NULL),
    ('Moong Dal (Dry)', 'VEGAN', 'PANTRY', 'DRY', 365, FALSE, 2.80, 348.00, 24.50, 59.90, 1.20, NULL),
    ('Toor Dal (Dry)', 'VEGAN', 'PANTRY', 'DRY', 365, FALSE, 2.80, 343.00, 22.30, 62.80, 1.50, NULL),
    ('Masoor Dal (Dry)', 'VEGAN', 'PANTRY', 'DRY', 365, FALSE, 2.80, 343.00, 25.10, 59.00, 0.70, NULL),
    ('Chana Dal (Dry)', 'VEGAN', 'PANTRY', 'DRY', 365, FALSE, 2.50, 372.00, 20.80, 59.80, 5.60, NULL),
    ('Peanut Butter (Unsweetened)', 'VEGAN', 'PANTRY', 'RAW', 180, FALSE, 1.00, 588.00, 25.10, 19.60, 50.40, NULL),
    ('Peanuts (Raw)', 'VEGAN', 'PANTRY', 'DRY', 180, FALSE, 1.00, 567.00, 25.80, 16.10, 49.20, NULL),
    ('Almonds', 'VEGAN', 'PANTRY', 'DRY', 270, FALSE, 1.00, 579.00, 21.20, 21.60, 49.90, NULL),
    ('Flax Seeds', 'VEGAN', 'PANTRY', 'DRY', 180, FALSE, 1.00, 534.00, 18.30, 28.90, 42.20, NULL),
    ('Chia Seeds', 'VEGAN', 'PANTRY', 'DRY', 365, FALSE, 1.00, 486.00, 16.50, 42.10, 30.70, NULL),

    -- Grains / Carbs (VEGAN)
    ('Rolled Oats (Dry)', 'VEGAN', 'PANTRY', 'DRY', 365, FALSE, 2.50, 379.00, 13.20, 67.70, 6.50, NULL),
    ('White Rice (Raw/Dry)', 'VEGAN', 'PANTRY', 'DRY', 365, FALSE, 2.80, 356.00, 7.10, 79.90, 0.70, NULL),
    ('Brown Rice (Raw/Dry)', 'VEGAN', 'PANTRY', 'DRY', 180, FALSE, 2.80, 362.00, 7.50, 76.20, 2.70, NULL),
    ('Quinoa (Dry)', 'VEGAN', 'PANTRY', 'DRY', 365, FALSE, 2.80, 368.00, 14.10, 64.20, 6.10, NULL),
    ('Whole Wheat Atta (Roti Flour)', 'VEGAN', 'PANTRY', 'DRY', 120, FALSE, 1.50, 341.00, 12.10, 69.40, 1.70, NULL),
    ('Poha (Flattened Rice)', 'VEGAN', 'PANTRY', 'DRY', 180, FALSE, 2.00, 346.00, 6.60, 77.30, 1.20, NULL),
    ('Besan (Gram Flour)', 'VEGAN', 'PANTRY', 'DRY', 180, FALSE, 1.50, 387.00, 22.40, 57.80, 6.70, NULL),
    ('Bread (Whole Wheat)', 'VEGAN', 'PANTRY', 'COOKED', 5, FALSE, 1.00, 252.00, 12.50, 43.10, 3.50, NULL),

    -- Vegetables / Aromatics (VEGAN)
    ('Spinach (Palak)', 'VEGAN', 'FRIDGE', 'RAW', 4, FALSE, 1.00, 23.00, 2.90, 3.60, 0.40, NULL),
    ('Cucumber', 'VEGAN', 'FRIDGE', 'RAW', 7, FALSE, 1.00, 15.00, 0.70, 3.60, 0.10, NULL),
    ('Tomato', 'VEGAN', 'FRIDGE', 'RAW', 7, FALSE, 1.00, 18.00, 0.90, 3.90, 0.20, NULL),
    ('Onion', 'VEGAN', 'PANTRY', 'RAW', 30, FALSE, 1.00, 40.00, 1.10, 9.30, 0.10, NULL),
    ('Bell Pepper (Capsicum)', 'VEGAN', 'FRIDGE', 'RAW', 7, FALSE, 1.00, 26.00, 1.00, 6.00, 0.20, NULL),
    ('Broccoli', 'VEGAN', 'FRIDGE', 'RAW', 6, FALSE, 1.00, 34.00, 2.80, 6.60, 0.40, NULL),
    ('Carrot', 'VEGAN', 'FRIDGE', 'RAW', 14, FALSE, 1.00, 41.00, 0.90, 9.60, 0.20, NULL),
    ('Garlic', 'VEGAN', 'PANTRY', 'RAW', 60, FALSE, 1.00, 149.00, 6.40, 33.10, 0.50, NULL),
    ('Ginger', 'VEGAN', 'FRIDGE', 'RAW', 21, FALSE, 1.00, 80.00, 1.80, 17.80, 0.80, NULL),
    ('Green Peas (Frozen)', 'VEGAN', 'FREEZER', 'RAW', 180, FALSE, 1.00, 77.00, 5.20, 13.70, 0.40, NULL),
    ('Sweet Corn (Frozen)', 'VEGAN', 'FREEZER', 'RAW', 180, FALSE, 1.00, 88.00, 3.30, 19.00, 1.40, NULL),
    ('Cauliflower', 'VEGAN', 'FRIDGE', 'RAW', 7, FALSE, 1.00, 25.00, 1.90, 5.00, 0.30, NULL),
    ('Potato', 'VEGAN', 'PANTRY', 'RAW', 21, FALSE, 1.00, 77.00, 2.00, 17.50, 0.10, NULL),

    -- Non-Veg (NON_VEG)
    ('Whole Eggs', 'NON_VEG', 'FRIDGE', 'RAW', 21, TRUE, 1.00, 143.00, 12.60, 0.70, 9.50, NULL),
    ('Egg Whites', 'NON_VEG', 'FRIDGE', 'RAW', 7, TRUE, 1.00, 52.00, 10.90, 0.70, 0.20, NULL),
    ('Chicken Breast (Raw)', 'NON_VEG', 'FRIDGE', 'RAW', 3, TRUE, 1.00, 120.00, 22.50, 0.00, 2.60, NULL),
    ('Rohu Fish (Raw)', 'NON_VEG', 'FRIDGE', 'RAW', 2, TRUE, 1.00, 97.00, 16.60, 0.00, 2.90, NULL),
    ('Salmon (Raw)', 'NON_VEG', 'FRIDGE', 'RAW', 2, TRUE, 1.00, 208.00, 20.40, 0.00, 13.40, NULL)
ON CONFLICT (canonical_name) DO NOTHING;
