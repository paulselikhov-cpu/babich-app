CREATE TABLE IF NOT EXISTS location_upgrades (
    location_id bigint NOT NULL REFERENCES locations(id) ON DELETE CASCADE,
    upgrade_code varchar(255) NOT NULL,
    PRIMARY KEY (location_id, upgrade_code)
);
