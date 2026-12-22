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

INSERT INTO cities (code, name, description, city_xp, city_level, mayor_activity_percent)
VALUES ('CENTRAL', 'Аврора', 'Первый город с полным набором системных локаций', 0, 1, 100)
    ON CONFLICT (code) DO NOTHING;

-- Адреса системных локаций из планировки aurora-v1.json.
INSERT INTO world_places (city_id, layout_key)
SELECT d.id, p.layout_key FROM cities d CROSS JOIN (VALUES
    ('aurora/ring/0/0'),
    ('aurora/ring/0/2'),
    ('aurora/ring/0/4'),
    ('aurora/ring/0/7'),
    ('aurora/ring/1/1'),
    ('aurora/ring/1/8'),
    ('aurora/ring/1/12'),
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
INSERT INTO locations (city_id, place_id, wallet_id, code, type, name, description, is_public, is_open, opened_at, xp_location, created_at)
SELECT d.id, p.id, w.id, 'CITY_HALL', 'SYSTEM', 'Мэрия', 'Управление городом. Здесь решаются все административные вопросы.', FALSE, TRUE, NOW(), 0, NOW()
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
INSERT INTO locations (city_id, place_id, wallet_id, code, type, name, description, is_public, is_open, opened_at, xp_location, created_at)
SELECT d.id, p.id, w.id, 'LENIN_SQUARE', 'SYSTEM', 'Площадь Ленина', 'Место народных голосований и собраний. Здесь проходят выборы мэра.', FALSE, TRUE, NOW(), 0, NOW()
FROM cities d
JOIN world_places p ON p.city_id = d.id AND p.layout_key = 'aurora/center/square'
CROSS JOIN new_wallet w
WHERE d.code = 'CENTRAL'
  AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'LENIN_SQUARE');

-- 3. Полицейский участок
WITH new_wallet AS (
    INSERT INTO wallets (balance, wallet_type)
    SELECT 0, 'LOCATION_WALLET'
    WHERE EXISTS (
        SELECT 1 FROM cities d WHERE d.code = 'CENTRAL'
          AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'POLICE_STATION')
    )
    RETURNING id
)
INSERT INTO locations (city_id, place_id, wallet_id, code, type, name, description, is_public, is_open, opened_at, xp_location, created_at)
SELECT d.id, p.id, w.id, 'POLICE_STATION', 'SYSTEM', 'Полицейский участок', 'База civic_role. Сюда обращаются по вопросам правопорядка.', FALSE, FALSE, NULL, 0, NOW()
FROM cities d
JOIN world_places p ON p.city_id = d.id AND p.layout_key = 'aurora/ring/0/0'
CROSS JOIN new_wallet w
WHERE d.code = 'CENTRAL'
  AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'POLICE_STATION');

-- 4. Тюрьма
WITH new_wallet AS (
    INSERT INTO wallets (balance, wallet_type)
    SELECT 0, 'LOCATION_WALLET'
    WHERE EXISTS (
        SELECT 1 FROM cities d WHERE d.code = 'CENTRAL'
          AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'PRISON')
    )
    RETURNING id
)
INSERT INTO locations (city_id, place_id, wallet_id, code, type, name, description, is_public, is_open, opened_at, xp_location, created_at)
SELECT d.id, p.id, w.id, 'PRISON', 'SYSTEM', 'Тюрьма', 'Место временного содержания нарушителей.', FALSE, FALSE, NULL, 0, NOW()
FROM cities d
JOIN world_places p ON p.city_id = d.id AND p.layout_key = 'aurora/ring/1/1'
CROSS JOIN new_wallet w
WHERE d.code = 'CENTRAL'
  AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'PRISON');

-- 5. Банк
WITH new_wallet AS (
    INSERT INTO wallets (balance, wallet_type)
    SELECT 0, 'LOCATION_WALLET'
    WHERE EXISTS (
        SELECT 1 FROM cities d WHERE d.code = 'CENTRAL'
          AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'BANK')
    )
    RETURNING id
)
INSERT INTO locations (city_id, place_id, wallet_id, code, type, name, description, is_public, is_open, opened_at, xp_location, created_at)
SELECT d.id, p.id, w.id, 'BANK', 'SYSTEM', 'Банк', 'Системная локация. Директор назначается мэрией. Вклады, ипотека и другие финансовые услуги.', FALSE, FALSE, NULL, 0, NOW()
FROM cities d
JOIN world_places p ON p.city_id = d.id AND p.layout_key = 'aurora/ring/0/2'
CROSS JOIN new_wallet w
WHERE d.code = 'CENTRAL'
  AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'BANK');

-- 6. Склад
WITH new_wallet AS (
    INSERT INTO wallets (balance, wallet_type)
    SELECT 0, 'LOCATION_WALLET'
    WHERE EXISTS (
        SELECT 1 FROM cities d WHERE d.code = 'CENTRAL'
          AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'WAREHOUSE')
    )
    RETURNING id
)
INSERT INTO locations (city_id, place_id, wallet_id, code, type, name, description, is_public, is_open, opened_at, xp_location, created_at)
SELECT d.id, p.id, w.id, 'WAREHOUSE', 'SYSTEM', 'Склад', 'Склад товаров города. Доступен жителям после открытия мэром.', FALSE, FALSE, NULL, 0, NOW()
FROM cities d
JOIN world_places p ON p.city_id = d.id AND p.layout_key = 'aurora/ring/1/12'
CROSS JOIN new_wallet w
WHERE d.code = 'CENTRAL'
  AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'WAREHOUSE');

-- 7. Магазин
WITH new_wallet AS (
    INSERT INTO wallets (balance, wallet_type)
    SELECT 0, 'LOCATION_WALLET'
    WHERE EXISTS (
        SELECT 1 FROM cities d WHERE d.code = 'CENTRAL'
          AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'GENERAL_MARKET')
    )
    RETURNING id
)
INSERT INTO locations (city_id, place_id, wallet_id, code, type, name, description, is_public, is_open, opened_at, xp_location, created_at)
SELECT d.id, p.id, w.id, 'GENERAL_MARKET', 'SYSTEM', 'Магазин', 'Главный магазин города', FALSE, TRUE, NOW(), 0, NOW()
FROM cities d
JOIN world_places p ON p.city_id = d.id AND p.layout_key = 'aurora/ring/0/4'
CROSS JOIN new_wallet w
WHERE d.code = 'CENTRAL'
  AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'GENERAL_MARKET');

-- 8. Рынок недвижимости
WITH new_wallet AS (
    INSERT INTO wallets (balance, wallet_type)
    SELECT 0, 'LOCATION_WALLET'
    WHERE EXISTS (
        SELECT 1 FROM cities d WHERE d.code = 'CENTRAL'
          AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'REAL_ESTATE_MARKET')
    )
    RETURNING id
)
INSERT INTO locations (city_id, place_id, wallet_id, code, type, name, description, is_public, is_open, opened_at, xp_location, created_at)
SELECT d.id, p.id, w.id, 'REAL_ESTATE_MARKET', 'SYSTEM', 'Рынок недвижимости', 'Купля-продажа локаций. Владелец назначается мэрией и берёт комиссию со сделок.', FALSE, FALSE, NULL, 0, NOW()
FROM cities d
JOIN world_places p ON p.city_id = d.id AND p.layout_key = 'aurora/ring/1/8'
CROSS JOIN new_wallet w
WHERE d.code = 'CENTRAL'
  AND NOT EXISTS (SELECT 1 FROM locations l WHERE l.city_id = d.id AND l.code = 'REAL_ESTATE_MARKET');

-- ===================================
UPDATE locations SET is_open = TRUE, opened_at = COALESCE(opened_at, NOW())
WHERE type = 'SYSTEM' AND code = 'GENERAL_MARKET' AND NOT is_open;

-- Прямые входы для системных зданий
-- ===================================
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

-- Полицейский участок: 3 комнаты
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Дежурная часть', 'Главное помещение участка', true, false, 0, 'DEFAULT', false, 'bolt'
FROM locations l WHERE l.code = 'POLICE_STATION'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Дежурная часть');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Кабинет следователя', 'Место допросов', true, false, 1, 'DEFAULT', true, 'bulb'
FROM locations l WHERE l.code = 'POLICE_STATION'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Кабинет следователя');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Обходной лист', 'Помещение для оформления', true, false, 2, 'DEFAULT', true, 'book'
FROM locations l WHERE l.code = 'POLICE_STATION'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Обходной лист');

-- Тюрьма: 3 комнаты
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Приёмный изолятор', 'Первичное размещение', true, false, 0, 'DEFAULT', false, 'sofa'
FROM locations l WHERE l.code = 'PRISON'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Приёмный изолятор');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Камера', 'Общая камера', true, false, 1, 'DEFAULT', true, 'moon'
FROM locations l WHERE l.code = 'PRISON'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Камера');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Комната свиданий', 'Место для встреч', true, false, 2, 'DEFAULT', true, 'heart'
FROM locations l WHERE l.code = 'PRISON'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Комната свиданий');

-- Банк: 3 комнаты
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Операционный зал', 'Главный зал банка', true, false, 0, 'DEFAULT', false, 'laptop'
FROM locations l WHERE l.code = 'BANK'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Операционный зал');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Хранилище', 'Место хранения ценностей', true, false, 1, 'DEFAULT', true, 'gift'
FROM locations l WHERE l.code = 'BANK'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Хранилище');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Кабинет директора', 'Кабинет управляющего банком', true, false, 2, 'DEFAULT', true, 'laptop'
FROM locations l WHERE l.code = 'BANK'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Кабинет директора');

-- Склад: 3 комнаты
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Приёмка', 'Зона приёма товара', true, false, 0, 'DEFAULT', false, 'gift'
FROM locations l WHERE l.code = 'WAREHOUSE'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Приёмка');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Стеллажи', 'Основное хранилище', true, false, 1, 'DEFAULT', true, 'gift'
FROM locations l WHERE l.code = 'WAREHOUSE'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Стеллажи');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Офис', 'Административное помещение', true, false, 2, 'DEFAULT', true, 'laptop'
FROM locations l WHERE l.code = 'WAREHOUSE'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Офис');

-- Магазин: 2 комнаты
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Торговый зал', 'Основная торговая площадь', true, false, 0, 'GENERAL_MARKET_MAIN', false, 'gift'
FROM locations l WHERE l.code = 'GENERAL_MARKET'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Торговый зал');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Подсобка', 'Подсобное помещение', true, false, 1, 'DEFAULT', true, 'broom'
FROM locations l WHERE l.code = 'GENERAL_MARKET'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Подсобка');

-- Рынок недвижимости: 2 комнаты
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Зал ожидания', 'Зона ожидания для клиентов', true, false, 0, 'DEFAULT', false, 'sofa'
FROM locations l WHERE l.code = 'REAL_ESTATE_MARKET'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Зал ожидания');
INSERT INTO rooms (location_id, name, description, store_history, is_custom, order_index, code, is_private, icon_key)
SELECT l.id, 'Кабинет риелтора', 'Офис для сделок с недвижимостью', true, false, 1, 'DEFAULT', true, 'home'
FROM locations l WHERE l.code = 'REAL_ESTATE_MARKET'
                   AND NOT EXISTS (SELECT 1 FROM rooms r WHERE r.location_id = l.id AND r.name = 'Кабинет риелтора');

-- Общий каталог магазина и пищевые характеристики
INSERT INTO catalog_items (code, name, item_type, image) VALUES
    ('apple', 'Яблоко', 'FOOD', '🍎'),
    ('bread', 'Батон', 'FOOD', '🍞'),
    ('milk', 'Молоко', 'FOOD', '🥛'),
    ('cheese', 'Сыр', 'FOOD', '🧀'),
    ('beef', 'Говядина', 'FOOD', '🥩'),
    ('water', 'Вода', 'FOOD', '💧')
ON CONFLICT (code) DO NOTHING;

INSERT INTO food_details (id, food_type, energy)
SELECT item.id, seed.food_type, seed.energy
FROM (VALUES
    ('apple', 'VEGETABLE', 5),
    ('bread', 'BAKERY', 12),
    ('milk', 'DAIRY', 8),
    ('cheese', 'DAIRY', 20),
    ('beef', 'MEAT', 30),
    ('water', 'DRINK', 3)
) AS seed(code, food_type, energy)
JOIN catalog_items item ON item.code = seed.code
ON CONFLICT (id) DO NOTHING;

-- Стартовый склад магазина в каждом городе
INSERT INTO location_items (location_id, catalog_item_id, price, stock)
SELECT l.id, item.id, seed.price, seed.stock
FROM locations l
CROSS JOIN (VALUES
    ('apple', 10, 17),
    ('bread', 15, 8),
    ('milk', 20, 5),
    ('cheese', 40, 3),
    ('beef', 60, 4),
    ('water', 8, 20)
) AS seed(item_code, price, stock)
JOIN catalog_items item ON item.code = seed.item_code
WHERE l.type = 'SYSTEM' AND l.code = 'GENERAL_MARKET'
ON CONFLICT (location_id, catalog_item_id) DO NOTHING;

-- Начальные шаблоны городской прогрессии и поручений мэра.
INSERT INTO city_level_templates (level_number, xp_threshold, upgrade_cost, mayor_features) VALUES
    (1, 0, 0, 'Базовые обязанности мэра и связь с системой'),
    (2, 800, 500, 'Расширенные поручения и управление развитием города'),
    (3, 1900, 1500, 'Новые возможности управления городом')
ON CONFLICT (level_number) DO NOTHING;

INSERT INTO city_task_templates
    (level_number, code, title, description, mandatory, objective_type, target_count, reward_xp, repeatable)
VALUES
    (1, 'REVIEW_TWO_APPLICATIONS', 'Рассмотреть заявления жителей',
     'Одобрите или отклоните два заявления жителей своего города.', true,
     'APPLICATIONS_RESOLVED', 2, 500, false),
    (1, 'REVIEW_APPLICATION_BONUS', 'Поддерживать работу приёмной',
     'Каждое рассмотренное заявление приносит дополнительный опыт городу.', false,
     'APPLICATIONS_RESOLVED', 1, 100, true),
    (2, 'REVIEW_FOUR_APPLICATIONS', 'Обеспечить работу городской приёмной',
     'Рассмотрите четыре заявления жителей своего города.', true,
     'APPLICATIONS_RESOLVED', 4, 300, false),
    (2, 'REVIEW_APPLICATION_BONUS', 'Не оставлять заявления без ответа',
     'Каждое рассмотренное заявление приносит дополнительный опыт городу.', false,
     'APPLICATIONS_RESOLVED', 1, 200, true),
    (3, 'REVIEW_SIX_APPLICATIONS', 'Укрепить доверие жителей',
     'Рассмотрите шесть заявлений жителей своего города.', true,
     'APPLICATIONS_RESOLVED', 6, 400, false),
    (3, 'REVIEW_APPLICATION_BONUS', 'Сохранять темп развития',
     'Каждое рассмотренное заявление приносит дополнительный опыт городу.', false,
     'APPLICATIONS_RESOLVED', 1, 150, true)
ON CONFLICT (level_number, code) DO NOTHING;

-- Уникальные коды нужны только для управляемых локаций.
UPDATE rooms r SET code = 'ROOM_' || r.id FROM locations l
 WHERE l.id = r.location_id AND l.type IN ('SYSTEM','BUSINESS') AND r.code = 'DEFAULT';
CREATE UNIQUE INDEX IF NOT EXISTS uq_room_code_per_location ON rooms(location_id, code) WHERE code <> 'DEFAULT';

CREATE UNIQUE INDEX IF NOT EXISTS uq_location_management ON location_users(location_id,role) WHERE role IN ('OWNER','DIRECTOR');
