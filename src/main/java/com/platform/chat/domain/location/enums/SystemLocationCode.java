package com.platform.chat.domain.location.enums;

import java.util.Set;

/**
 * Коды системных локаций города — хранятся в {@code Location.code}.
 *
 * <p>Уникальность кода составная: {@code UNIQUE (city_id, code)}.
 * У каждого города своя «Площадь Ленина», поэтому код повторяется между
 * городами — как «сервер» в онлайн-игре, к которому подключается персонаж.
 * Поэтому код резолвится ТОЛЬКО в пределах города текущего персонажа:
 * {@code GET /api/locations/by-code/{code}} берёт город из principal, а не из URL.
 *
 * <p>Эти значения запрещены для пользовательских локаций (проверка в
 * {@code LocationService.createLocation}) — иначе игрок занял бы код мэрии.</p>
 */
public final class SystemLocationCode {

    /** Мэрия*/
    public static final String CITY_HALL = "CITY_HALL";
    /** Площадь Ленина*/
    public static final String LENIN_SQUARE = "LENIN_SQUARE";
    /** Магазин*/
    public static final String GENERAL_MARKET = "GENERAL_MARKET";
    public static final String MINT = "MINT";

    private static final Set<String> FIXED = Set.of(CITY_HALL, LENIN_SQUARE, GENERAL_MARKET);
    private static final Set<String> ALL = Set.of(CITY_HALL, LENIN_SQUARE, GENERAL_MARKET, MINT);

    public static Set<String> fixedLocations() {
        return FIXED;
    }

    private SystemLocationCode() {
    }

    /** Зарезервирован ли код под системную локацию. */
    public static boolean isReserved(String code) {
        return code != null && (ALL.contains(code) || isMint(code));
    }

    public static boolean isMint(String code) {
        return MINT.equals(code) || (code != null && code.matches("MINT_[0-9]+"));
    }

    /** Все системные коды. */
    public static Set<String> all() {
        return ALL;
    }

    /**
     * Человекочитаемое имя системной локации по коду (для сидера и логов).
     * Для неизвестного кода возвращается сам код.
     */
    public static String displayName(String code) {
        return switch (code) {
            case CITY_HALL -> "Мэрия";
            case LENIN_SQUARE -> "Площадь Ленина";
            case GENERAL_MARKET -> "Магазин";
            case MINT -> "Монетный двор";
            default -> code;
        };
    }
}
