ALTER TABLE app_presence SET UNLOGGED;
ALTER TABLE character_presence SET UNLOGGED;

INSERT INTO world_instance (id, world_id)
VALUES (1, gen_random_uuid())
ON CONFLICT (id) DO NOTHING;

-- ===================================
-- Шаблоны локаций (начальные данные)
-- ON CONFLICT DO NOTHING = если запись уже есть — пропустить
-- это важно чтобы при каждом перезапуске Spring не дублировал данные
-- ===================================

-- Хрущевка — бесплатная, нерасширяемая
INSERT INTO location_templates (code, name, description, price_coin, is_extendable, extend_price_coin)
VALUES ('KHRUSHCHEVKA', 'Хрущевка', 'Уютная советская квартира', 0, false, null)
    ON CONFLICT (code) DO NOTHING;

-- Частный дом — платный, расширяемый
INSERT INTO location_templates (code, name, description, price_coin, is_extendable, extend_price_coin)
VALUES ('PRIVATE_HOUSE', 'Частный дом', 'Просторный дом который можно достраивать', 100, true, 10)
    ON CONFLICT (code) DO NOTHING;

-- ===================================
-- Комнаты шаблона Хрущевка
-- subquery вместо хардкода id — находим id шаблона по коду
-- ===================================
INSERT INTO template_rooms (template_id, name, description, order_index, code)
SELECT id, 'Кухня', 'Место для посиделок за чаем', 1, 'DEFAULT'
FROM location_templates WHERE code = 'KHRUSHCHEVKA'
                          AND NOT EXISTS (
        SELECT 1 FROM template_rooms tr
                          JOIN location_templates lt ON tr.template_id = lt.id
        WHERE lt.code = 'KHRUSHCHEVKA' AND tr.name = 'Кухня'
    );

INSERT INTO template_rooms (template_id, name, description, order_index, code)
SELECT id, 'Зал', 'Главная комната', 2, 'DEFAULT'
FROM location_templates WHERE code = 'KHRUSHCHEVKA'
                          AND NOT EXISTS (
        SELECT 1 FROM template_rooms tr
                          JOIN location_templates lt ON tr.template_id = lt.id
        WHERE lt.code = 'KHRUSHCHEVKA' AND tr.name = 'Зал'
    );

INSERT INTO template_rooms (template_id, name, description, order_index, code)
SELECT id, 'Спальня', 'Тихое место для отдыха', 3, 'DEFAULT'
FROM location_templates WHERE code = 'KHRUSHCHEVKA'
                          AND NOT EXISTS (
        SELECT 1 FROM template_rooms tr
                          JOIN location_templates lt ON tr.template_id = lt.id
        WHERE lt.code = 'KHRUSHCHEVKA' AND tr.name = 'Спальня'
    );

INSERT INTO template_rooms (template_id, name, description, order_index, code)
SELECT id, 'Туалет', 'Сами знаете', 4, 'DEFAULT'
FROM location_templates WHERE code = 'KHRUSHCHEVKA'
                          AND NOT EXISTS (
        SELECT 1 FROM template_rooms tr
                          JOIN location_templates lt ON tr.template_id = lt.id
        WHERE lt.code = 'KHRUSHCHEVKA' AND tr.name = 'Туалет'
    );

INSERT INTO template_rooms (template_id, name, description, order_index, code)
SELECT id, 'Прихожая', 'Вход в квартиру', 5, 'DEFAULT'
FROM location_templates WHERE code = 'KHRUSHCHEVKA'
                          AND NOT EXISTS (
        SELECT 1 FROM template_rooms tr
                          JOIN location_templates lt ON tr.template_id = lt.id
        WHERE lt.code = 'KHRUSHCHEVKA' AND tr.name = 'Прихожая'
    );

-- ===================================
-- Комнаты шаблона Частный дом
-- ===================================
INSERT INTO template_rooms (template_id, name, description, order_index, code)
SELECT id, 'Кухня', 'Большая кухня', 1, 'DEFAULT'
FROM location_templates WHERE code = 'PRIVATE_HOUSE'
                          AND NOT EXISTS (
        SELECT 1 FROM template_rooms tr
                          JOIN location_templates lt ON tr.template_id = lt.id
        WHERE lt.code = 'PRIVATE_HOUSE' AND tr.name = 'Кухня'
    );

INSERT INTO template_rooms (template_id, name, description, order_index, code)
SELECT id, 'Гостиная', 'Просторная гостиная', 2, 'DEFAULT'
FROM location_templates WHERE code = 'PRIVATE_HOUSE'
                          AND NOT EXISTS (
        SELECT 1 FROM template_rooms tr
                          JOIN location_templates lt ON tr.template_id = lt.id
        WHERE lt.code = 'PRIVATE_HOUSE' AND tr.name = 'Гостиная'
    );

INSERT INTO template_rooms (template_id, name, description, order_index, code)
SELECT id, 'Двор', 'Место для отдыха на улице', 3, 'DEFAULT'
FROM location_templates WHERE code = 'PRIVATE_HOUSE'
                          AND NOT EXISTS (
        SELECT 1 FROM template_rooms tr
                          JOIN location_templates lt ON tr.template_id = lt.id
        WHERE lt.code = 'PRIVATE_HOUSE' AND tr.name = 'Двор'
    );

-- ===================================
-- Дефолтный город
-- ===================================
INSERT INTO location_templates (code, name, description, price_coin, is_extendable, extend_price_coin)
SELECT 'BUSINESS_KIOSK', 'Киоск', 'Торговое помещение', price_coin, false, null
FROM location_templates WHERE code = 'PRIVATE_HOUSE'
ON CONFLICT (code) DO NOTHING;

INSERT INTO template_rooms (template_id, name, description, order_index, code)
SELECT t.id, 'Торговый зал', 'Основная комната киоска', 1, 'DEFAULT'
FROM location_templates t WHERE t.code = 'BUSINESS_KIOSK'
  AND NOT EXISTS (SELECT 1 FROM template_rooms r WHERE r.template_id = t.id AND r.order_index = 1);

INSERT INTO cities (code, name, description, map_version)
VALUES ('CENTRAL', 'Аврора', 'Первый город', 0)
    ON CONFLICT (code) DO NOTHING;

-- Адреса системных локаций из планировки aurora-v1.json.
INSERT INTO world_places (city_id, layout_key)
SELECT d.id, p.layout_key FROM cities d CROSS JOIN (VALUES
    ('aurora/ring/0/4'),
    ('aurora/ring/0/7'),
    ('aurora/center/square')
) AS p(layout_key)
WHERE d.code = 'CENTRAL'
ON CONFLICT (city_id, layout_key) DO NOTHING;

ALTER TABLE locations DROP CONSTRAINT IF EXISTS fk_location_place_city;
ALTER TABLE locations ADD CONSTRAINT fk_location_place_city
    FOREIGN KEY (city_id, place_id) REFERENCES world_places (city_id, id);

-- ===================================
-- Системные локации: type = 'SYSTEM', конкретный вид — в колонке code.
-- Это те же коды, что в SystemLocationCode (бэкенд). Уникальность кода —
-- составная (city_id, code): у каждого города своя «Площадь Ленина».
-- ===================================

-- 1. Мэрия
WITH new_wallet AS (
    INSERT INTO wallets (balance, wallet_type)
    SELECT 0, 'LOCATION_WALLET'
    WHERE EXISTS (
        SELECT 1 FROM cities d WHERE d.code = 'CENTRAL'
          AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'CITY_HALL')
    )
    RETURNING id
)
INSERT INTO locations (city_id, place_id, wallet_id, code, type, name, description, is_public, is_open, opened_at, created_at)
SELECT d.id, p.id, w.id, 'CITY_HALL', 'SYSTEM', 'Мэрия', 'Управление городом. Здесь решаются все административные вопросы.', TRUE, TRUE, NOW(), NOW()
FROM cities d
JOIN world_places p ON p.city_id = d.id AND p.layout_key = 'aurora/ring/0/7'
CROSS JOIN new_wallet w
WHERE d.code = 'CENTRAL'
  AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'CITY_HALL');

-- 2. Площадь Ленина
WITH new_wallet AS (
    INSERT INTO wallets (balance, wallet_type)
    SELECT 0, 'LOCATION_WALLET'
    WHERE EXISTS (
        SELECT 1 FROM cities d WHERE d.code = 'CENTRAL'
          AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'LENIN_SQUARE')
    )
    RETURNING id
)
INSERT INTO locations (city_id, place_id, wallet_id, code, type, name, description, is_public, is_open, opened_at, created_at)
SELECT d.id, p.id, w.id, 'LENIN_SQUARE', 'SYSTEM', 'Площадь Ленина', 'Место народных голосований и собраний. Здесь проходят выборы мэра.', TRUE, TRUE, NOW(), NOW()
FROM cities d
JOIN world_places p ON p.city_id = d.id AND p.layout_key = 'aurora/center/square'
CROSS JOIN new_wallet w
WHERE d.code = 'CENTRAL'
  AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'LENIN_SQUARE');

-- 3. Магазин
WITH new_wallet AS (
    INSERT INTO wallets (balance, wallet_type)
    SELECT 0, 'LOCATION_WALLET'
    WHERE EXISTS (
        SELECT 1 FROM cities d WHERE d.code = 'CENTRAL'
          AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'GENERAL_MARKET')
    )
    RETURNING id
)
INSERT INTO locations (city_id, place_id, wallet_id, code, type, name, description, is_public, is_open, opened_at, created_at)
SELECT d.id, p.id, w.id, 'GENERAL_MARKET', 'SYSTEM', 'Магазин', 'Главный магазин города', TRUE, TRUE, NOW(), NOW()
FROM cities d
JOIN world_places p ON p.city_id = d.id AND p.layout_key = 'aurora/ring/0/4'
CROSS JOIN new_wallet w
WHERE d.code = 'CENTRAL'
  AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'GENERAL_MARKET');

-- ===================================
UPDATE locations SET is_open = TRUE, opened_at = COALESCE(opened_at, NOW())
WHERE type = 'SYSTEM' AND code = 'GENERAL_MARKET' AND NOT is_open;

-- Прямые входы для системных зданий
-- ===================================
CREATE INDEX IF NOT EXISTS ix_locations_tax_next_at ON locations(tax_next_at, id) WHERE tax_next_at IS NOT NULL;
UPDATE locations
SET tax_period_start = opened_at,
    tax_next_at = (date_trunc('week', opened_at AT TIME ZONE 'UTC') + INTERVAL '1 week') AT TIME ZONE 'UTC'
WHERE type = 'SYSTEM' AND is_open AND tax_period_start IS NULL;

INSERT INTO world_buildings (place_id, mode, floors)
SELECT place_id, 'DIRECT', 1 FROM locations
WHERE type = 'SYSTEM' AND code <> 'LENIN_SQUARE'
ON CONFLICT (place_id) DO NOTHING;

INSERT INTO world_units (building_id, place_id, unit_number, listed)
SELECT id, place_id, 1, FALSE FROM world_buildings WHERE mode='DIRECT'
ON CONFLICT (building_id, unit_number) DO NOTHING;

UPDATE locations l SET unit_id = u.id FROM world_units u
JOIN world_buildings b ON b.id = u.building_id
WHERE l.place_id = u.place_id AND b.mode = 'DIRECT' AND l.type = 'SYSTEM' AND l.unit_id IS NULL;

ALTER TABLE world_units DROP CONSTRAINT IF EXISTS fk_unit_building_place;
ALTER TABLE world_units ADD CONSTRAINT fk_unit_building_place
    FOREIGN KEY (building_id, place_id) REFERENCES world_buildings (id, place_id) ON DELETE CASCADE;
ALTER TABLE locations DROP CONSTRAINT IF EXISTS fk_location_unit_place;
ALTER TABLE locations ADD CONSTRAINT fk_location_unit_place
    FOREIGN KEY (unit_id, place_id) REFERENCES world_units (id, place_id);

-- ===================================
-- Комнаты для системных локаций
-- ===================================

-- Мэрия: 3 комнаты
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Приёмная', 'Место ожидания приёма', true, false, 0, 'CITY_HALL_RECEPTION', false, 'sofa'
FROM locations l WHERE l.code = 'CITY_HALL'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Приёмная');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Зал заседаний', 'Здесь проходят совещания в мэрии', true, false, 1, 'DEFAULT', true, 'mic'
FROM locations l WHERE l.code = 'CITY_HALL'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Зал заседаний');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Кабинет мэра', 'Личный кабинет главы города', true, false, 2, 'CITY_HALL_MAYORS_OFFICE', true, 'crown'
FROM locations l WHERE l.code = 'CITY_HALL'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Кабинет мэра');

-- Площадь Ленина: 2 комнаты
UPDATE rooms SET name = 'Площадь Ленина' WHERE code = 'LENIN_SQUARE_MAIN' AND name = 'Площадь';
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Площадь Ленина', 'Открытое пространство для собраний', true, false, 0, 'LENIN_SQUARE_MAIN', false, 'chat'
FROM locations l WHERE l.code = 'LENIN_SQUARE'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.code = 'LENIN_SQUARE_MAIN');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Тёплые трубы', 'Место для ночлега бомжей', true, false, 1, 'LENIN_SQUARE_HOMELESS', true, 'moon'
FROM locations l WHERE l.code = 'LENIN_SQUARE'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Тёплые трубы');

-- Магазин: 2 комнаты
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Торговый зал', 'Основная торговая площадь', true, false, 0, 'GENERAL_MARKET_MAIN', false, 'gift'
FROM locations l WHERE l.code = 'GENERAL_MARKET'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Торговый зал');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Подсобка', 'Подсобное помещение', true, false, 1, 'DEFAULT', true, 'broom'
FROM locations l WHERE l.code = 'GENERAL_MARKET'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Подсобка');

-- Общий каталог магазина и пищевые характеристики
INSERT INTO catalog_items (code, name, item_type, image, base_price) VALUES
    ('apple', 'Яблоко', 'FOOD', '🍎', 10),
    ('bread', 'Батон', 'FOOD', '🍞', 3),
    ('milk', 'Молоко', 'FOOD', '🥛', 20),
    ('cheese', 'Сыр', 'FOOD', '🧀', 40),
    ('beef', 'Говядина', 'FOOD', '🥩', 60),
    ('water', 'Вода', 'FOOD', '💧', 8)
ON CONFLICT (code) DO NOTHING;

INSERT INTO food_details (id, food_type, energy)
SELECT item.id, seed.food_type, seed.energy
FROM (VALUES
    ('apple', 'VEGETABLE', 5),
    ('bread', 'BAKERY', 20),
    ('milk', 'DAIRY', 8),
    ('cheese', 'DAIRY', 20),
    ('beef', 'MEAT', 30),
    ('water', 'DRINK', 3)
) AS seed(code, food_type, energy)
JOIN catalog_items item ON item.code = seed.code
ON CONFLICT (id) DO NOTHING;

-- Стартовая витрина системных и частных магазинов.
INSERT INTO location_items (location_id, catalog_item_id, price, stock)
SELECT l.id, item.id, item.base_price, 0
FROM locations l
LEFT JOIN location_templates t ON t.id = l.template_id
CROSS JOIN catalog_items item
WHERE item.code IN ('bread', 'apple')
  AND ((l.type = 'SYSTEM' AND l.code = 'GENERAL_MARKET')
    OR (l.type = 'BUSINESS' AND t.code = 'BUSINESS_KIOSK'))
ORDER BY l.id, CASE item.code WHEN 'bread' THEN 0 ELSE 1 END
ON CONFLICT (location_id, catalog_item_id) DO NOTHING;

-- Покупные уровни мэрии.
INSERT INTO city_level_templates (level_number, upgrade_cost, mayor_features) VALUES
    (1, 0, 'Базовые функции мэрии'),
    (2, 500, 'Третье кольцо и промышленный участок I-01'),
    (3, 1500, 'Район среднего класса и промышленный участок I-02'),
    (4, 2500, 'Промышленный участок I-03'),
    (5, 3500, 'Четвёртое кольцо и промышленный участок I-04'),
    (6, 4500, 'Промышленный участок I-05'),
    (7, 5500, 'Деревня и промышленный участок I-06'),
    (8, 6500, 'Промышленный участок I-07'),
    (9, 7500, 'Пятое кольцо и промышленный участок I-08'),
    (10, 8500, 'Промышленный участок I-09'),
    (11, 9500, 'Богатый район и промышленный участок I-10')
ON CONFLICT (level_number) DO UPDATE SET mayor_features = EXCLUDED.mayor_features;

-- Уникальные коды нужны только для управляемых локаций.
UPDATE rooms r SET code = 'ROOM_' || r.id FROM locations l
 WHERE l.id = r.location_id AND l.type IN ('SYSTEM','BUSINESS') AND r.code = 'DEFAULT';
CREATE UNIQUE INDEX IF NOT EXISTS uq_room_code_per_location ON rooms(location_id, code) WHERE code <> 'DEFAULT';

CREATE UNIQUE INDEX IF NOT EXISTS uq_location_management ON location_users(location_id,role) WHERE role IN ('OWNER','DIRECTOR');
