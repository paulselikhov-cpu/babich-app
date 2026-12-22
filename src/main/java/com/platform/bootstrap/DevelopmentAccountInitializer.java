package com.platform.bootstrap;

import com.platform.auth.entity.User;
import com.platform.auth.repository.UserRepository;
import com.platform.chat.domain.chatUser.dto.CreateChatUserRequest;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationTemplate;
import com.platform.chat.domain.location.enums.SystemLocationCode;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationTemplateRepository;
import com.platform.chat.domain.location.service.LocationService;
import com.platform.chat.domain.location.service.SystemLocationOwnershipService;
import com.platform.chat.domain.room.entity.Room;
import com.platform.chat.domain.room.enums.RoomCode;
import com.platform.chat.domain.room.repository.RoomRepository;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import com.platform.chat.domain.worldMap.Place;
import com.platform.chat.domain.worldMap.PlaceRepository;
import com.platform.chat.engines.chatRoom.repository.MessageRepository;
import com.platform.chat.engines.chatRoom.service.MessageService;
import com.platform.chat.engines.application.enums.ApplicationType;
import com.platform.chat.engines.application.service.ApplicationService;
import com.platform.chat.features.social.SocialService;
import com.platform.chat.features.direct.DirectService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.core.env.Environment;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import java.util.UUID;

@Component
@Profile("!prod & !cluster-peer")
@RequiredArgsConstructor
@Slf4j
public class DevelopmentAccountInitializer implements ApplicationRunner {
    private static final String USERNAME = "joks";
    private static final String EMAIL = "joks@local.test";
    private static final String CHARACTER_NAME = "Павел";
    private static final String KISSKA_USERNAME = "kisska";
    private static final String KISSKA_EMAIL = "kisska@local.test";
    private static final String KISSKA_CHARACTER_NAME = "Лена";
    private static final String CITY_CODE = "CENTRAL";
    private static final String HOME_CODE = "JOKSHOME";
    private static final String HOME_TEMPLATE = "KHRUSHCHEVKA";
    private static final String TEST_MESSAGE_PREFIX = "[DEV TEST] ";
    private static final int CITY_HALL_TEST_MESSAGES_PER_AUTHOR = 500;
    private static final int LENIN_SQUARE_TEST_MESSAGES_PER_AUTHOR = 50;

    private final Environment environment;
    private final UserRepository userRepository;
    private final ChatUserRepository chatUserRepository;
    private final CityRepository cityRepository;
    private final ChatUserService chatUserService;
    private final LocationRepository locationRepository;
    private final LocationTemplateRepository locationTemplateRepository;
    private final LocationService locationService;
    private final SystemLocationOwnershipService ownership;
    private final RoomRepository roomRepository;
    private final MessageRepository messageRepository;
    private final MessageService messageService;
    private final PasswordEncoder passwordEncoder;
    private final ApplicationService applications;
    private final SocialService social;
    private final DirectService direct;
    private final PlaceRepository places;
    private final MapLayoutCatalog map;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String joksPassword = environment.getProperty("JOKS_DEFAULT_PASSWORD");
        String kisskaPassword = environment.getProperty("KISSKA_DEFAULT_PASSWORD");
        String socialPassword = environment.getProperty("BABICH_DEV_SOCIAL_PASSWORD");
        User joks = userRepository.findByUsername(USERNAME).orElse(null);
        User kisska = userRepository.findByUsername(KISSKA_USERNAME).orElse(null);
        if (joks == null && kisska == null
                && !StringUtils.hasText(joksPassword)
                && !StringUtils.hasText(kisskaPassword)
                && !StringUtils.hasText(socialPassword)) {
            log.info("Default development accounts and chat data skipped: passwords are not configured");
            return;
        }

        City city = cityRepository.findByCode(CITY_CODE)
                .orElseThrow(() -> new IllegalStateException(
                        "Default development account requires the CENTRAL city"));

        if (StringUtils.hasText(socialPassword)) seedSocial(city, socialPassword);

        if (StringUtils.hasText(joksPassword)) {
            joks = ensureAccount(USERNAME, EMAIL, joksPassword);
        }
        if (StringUtils.hasText(kisskaPassword)) {
            kisska = ensureAccount(KISSKA_USERNAME, KISSKA_EMAIL, kisskaPassword);
        }

        ChatUser joksCharacter = joks == null ? null : ensureCharacter(joks, city, CHARACTER_NAME);
        if (joksCharacter != null) {
            ensureHome(joksCharacter);
        }
        ChatUser kisskaCharacter = kisska == null
                ? null
                : ensureCharacter(kisska, city, KISSKA_CHARACTER_NAME);

        if (joksCharacter == null || kisskaCharacter == null) {
            log.info("Development chat messages skipped: both joks and kisska accounts must be available");
            return;
        }
        social.ensureDevelopmentFriendship(joksCharacter.getId(), kisskaCharacter.getId());
        locationService.createDevelopmentNeighbor(freeHomeTemplate().getId(), kisskaCharacter.getId());
        seedMayorScenario(city, joksCharacter, kisskaCharacter);

        seedMessages(city, joksCharacter, kisskaCharacter,
                SystemLocationCode.CITY_HALL, RoomCode.CITY_HALL_RECEPTION, CITY_HALL_TEST_MESSAGES_PER_AUTHOR);
        seedMessages(city, joksCharacter, kisskaCharacter,
                SystemLocationCode.LENIN_SQUARE, RoomCode.LENIN_SQUARE_MAIN,
                LENIN_SQUARE_TEST_MESSAGES_PER_AUTHOR);
        log.info("Default development accounts, characters, and chat messages are ready");
    }

    private void seedSocial(City central, String password) {
        ChatUser first = ensureSocialCharacter(central, "social-one", "Леонид", password);
        ChatUser second = ensureSocialCharacter(central, "social-two", "Ирина", password);
        social.change(first.getUsername(), first.getId(), second.getId(), SocialService.Action.REQUEST);
        social.change(second.getUsername(), second.getId(), first.getId(), SocialService.Action.ACCEPT);
        long conversation = direct.open(first.getUsername(), first.getId(), second.getId()).id();
        direct.send(first.getUsername(), first.getId(), conversation,
                UUID.fromString("e64385d5-8238-43ef-ac20-6550c980bc53"), "[DEV TEST] Привет, Ирина!");
        direct.send(second.getUsername(), second.getId(), conversation,
                UUID.fromString("a6bc240e-39c1-4f33-a58d-b624c0a7a370"), "[DEV TEST] Привет, Леонид!");

        City other = cityRepository.findByCode("DEV_SOCIAL").orElseGet(() -> {
            var city = new City();
            city.setCode("DEV_SOCIAL");
            city.setName("Соседний город");
            cityRepository.save(city);
            places.saveAll(map.layout().places().stream()
                    .map(plot -> new Place(city, plot.key())).toList());
            return city;
        });
        ensureSocialCharacter(other, "social-other", "Саша", password);
        if (locationRepository.findByCityIdAndCode(other.getId(), SystemLocationCode.CITY_HALL).isEmpty()) {
            var centralHall = locationRepository.findByCityIdAndCode(central.getId(), SystemLocationCode.CITY_HALL).orElseThrow();
            var hall = new Location();
            hall.setCity(other);
            hall.setPlace(places.findByCityIdAndLayoutKey(other.getId(), centralHall.getPlace().getLayoutKey()).orElseThrow());
            hall.setCode(SystemLocationCode.CITY_HALL);
            hall.setName(centralHall.getName());
            hall.setType(LocationType.SYSTEM);
            hall.setWallet(Wallet.locationWallet());
            locationRepository.save(hall);
            var room = new Room();
            room.setLocation(hall);
            room.setName("Приёмная");
            roomRepository.save(room);
        }
    }

    private ChatUser ensureSocialCharacter(City city, String username, String name, String password) {
        return ensureCharacter(ensureAccount(username, username + "@local.test", password), city, name);
    }

    private void seedMayorScenario(City city, ChatUser mayor, ChatUser applicant) {
        if (!environment.getProperty("BABICH_DEVELOPMENT_MAYOR_LEVEL_UP", Boolean.class, false)
                || city.getCityLevel() != 1 || city.getCityXp() != 0) return;

        mayor.setCivicRole(CivicRole.MAYOR);
        ownership.assignMayorOwnership(city.getId(), mayor);
        var office = locationRepository.findByCityIdAndCode(city.getId(), SystemLocationCode.CITY_HALL)
                .orElseThrow();
        office.getWallet().setBalance(Math.max(5000, office.getWallet().getBalance()));
        for (int i = 0; i < 3; i++) {
            var application = applications.createPendingApplication(applicant.getUserId(), applicant.getId(), city.getId(),
                    ApplicationType.REGISTER_PASSPORT, "{}");
            applications.rejectApplication(application.getId(), "Заявка отклонена в тестовом сценарии",
                    mayor.getId(), city.getId(), true);
        }
    }

    private void ensureHome(ChatUser character) {
        if (locationRepository.existsByCityIdAndCode(character.getCityId(), HOME_CODE)) {
            return;
        }

        LocationTemplate template = freeHomeTemplate();
        long balance = character.getWallet().getBalance();
        locationService.createDevelopmentHome(template.getId(), character.getId(), HOME_CODE, "Дом Павла");
        if (character.getWallet().getBalance() != balance) {
            throw new IllegalStateException("Development home changed the character balance");
        }
    }

    private LocationTemplate freeHomeTemplate() {
        LocationTemplate template = locationTemplateRepository.findByCode(HOME_TEMPLATE)
                .orElseThrow(() -> new IllegalStateException("Development home template is missing"));
        if (!Long.valueOf(0).equals(template.getPriceCoin())
                || template.getTemplateRooms() == null || template.getTemplateRooms().isEmpty()) {
            throw new IllegalStateException("Development home requires a free template with base rooms");
        }

        return template;
    }

    private User ensureAccount(String username, String email, String password) {
        User user = userRepository.findByUsername(username)
                .orElseGet(() -> createUser(username, email, password));
        if (!passwordEncoder.matches(password, user.getPassword())) {
            user.setPassword(passwordEncoder.encode(password));
            userRepository.save(user);
        }
        return user;
    }

    private User createUser(String username, String email, String password) {
        if (userRepository.existsByEmail(email)) {
            throw new IllegalStateException(
                    "Cannot create default development account '" + username + "': email is already in use");
        }
        User user = new User();
        user.setUsername(username);
        user.setEmail(email);
        user.setPassword(passwordEncoder.encode(password));
        return userRepository.save(user);
    }

    private ChatUser ensureCharacter(User user, City city, String characterName) {
        ChatUser character = chatUserRepository.findByUserIdAndCityId(user.getId(), city.getId())
                .orElse(null);
        if (character == null) {
            CreateChatUserRequest request = new CreateChatUserRequest();
            request.setCharacterName(characterName);
            request.setCityId(city.getId());
            return chatUserService.createChatUser(user.getId(), request);
        }

        if (!characterName.equals(character.getCharacterName())) {
            if (chatUserRepository.existsByCharacterNameAndCityId(characterName, city.getId())) {
                throw new IllegalStateException(
                        "Cannot rename development character: name is already in use in CENTRAL");
            }
            character.setCharacterName(characterName);
            return chatUserRepository.save(character);
        }
        return character;
    }

    private void seedMessages(
            City city,
            ChatUser joksCharacter,
            ChatUser kisskaCharacter,
            String locationCode,
            RoomCode roomCode,
            int targetPerAuthor
    ) {
        Location location = locationRepository.findByCityIdAndCode(city.getId(), locationCode)
                .orElseThrow(() -> new IllegalStateException(
                        "Development chat location is missing: " + locationCode));
        Room room = roomRepository.findByLocationIdOrderByOrderIndex(location.getId()).stream()
                .filter(candidate -> roomCode.name().equals(candidate.getCode()))
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Development chat room is missing: " + locationCode + "/" + roomCode));
        if (!Boolean.TRUE.equals(room.getStoreHistory())) {
            throw new IllegalStateException(
                    "Development chat room must store message history: " + locationCode);
        }

        seedMessages(room, joksCharacter, targetPerAuthor);
        seedMessages(room, kisskaCharacter, targetPerAuthor);
    }

    private void seedMessages(Room room, ChatUser author, int targetCount) {
        long existingCount = messageRepository.countByRoomIdAndCharacterIdAndContentStartingWith(
                room.getId(), author.getId(), TEST_MESSAGE_PREFIX);
        for (long number = existingCount + 1; number <= targetCount; number++) {
            messageService.saveMessage(
                    room,
                    author,
                    TEST_MESSAGE_PREFIX + author.getUsername() + " #" + number,
                    null);
        }
    }
}
