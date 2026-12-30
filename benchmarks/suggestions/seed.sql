-- One benchmark user (id 900001) with a small fridge. Safe to run again.
INSERT INTO user_service.users (id, email, password_hash, email_verified)
VALUES (900001, 'benchmark@example.test', 'not-a-login', true)
ON CONFLICT (id) DO NOTHING;

INSERT INTO user_service.dietary_preferences (user_id, type, value)
VALUES (900001, 'ALLERGY', 'hải sản'), (900001, 'TAG_PREFERENCE', 'vegetarian')
ON CONFLICT (user_id, type, value) DO NOTHING;

INSERT INTO user_service.calorie_goals (user_id, calorie_target, protein_target, carb_target, fat_target)
VALUES (900001, 2000, 120, 220, 60)
ON CONFLICT (user_id) DO NOTHING;

DELETE FROM inventory_service.user_ingredients WHERE user_id = 900001;
INSERT INTO inventory_service.user_ingredients (user_id, ingredient_name, normalized_name, quantity, unit, expiry_date)
SELECT 900001, name, name, 500, 'g', current_date + days
FROM (VALUES ('trung ga', 2), ('ca chua', 3), ('hanh la', 2), ('toi', 20), ('hanh tay', 14),
             ('thit bo', 3), ('ca rot', 10), ('khoai tay', 14), ('sua tuoi', 5), ('gao', 90)) AS fridge(name, days);
