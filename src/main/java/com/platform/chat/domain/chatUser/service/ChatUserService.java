package com.platform.chat.domain.chatUser.service;

import com.platform.auth.entity.User;
import com.platform.auth.repository.UserRepository;
import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.dto.CreateChatUserRequest;
import com.platform.chat.domain.chatUser.dto.CharacterRankingEntry;
import com.platform.chat.domain.chatUser.dto.CharacterUpdateRequest;
import com.platform.chat.domain.chatUser.dto.PublicCharacterProfile;
import com.platform.chat.domain.chatUser.enums.ChatRole;
import com.platform.chat.domain.chatUser.enums.CivicRole;
import com.platform.chat.domain.chatUser.enums.Profession;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.district.repository.DistrictRepository;
import com.platform.chat.domain.location.service.SystemLocationOwnershipService;
import com.platform.chat.domain.wallet.entity.Wallet;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatUserService {

    private final ChatUserRepository chatUserRepository;
    private final UserRepository userRepository;
    private final PersonLevelService personLevelService;
    private final DistrictRepository districtRepository;
    private final SystemLocationOwnershipService systemLocationOwnershipService;

    // получить всех персонажей
    public List<ChatUser> getAllChatUsers() {
        return chatUserRepository.findAll();
    }

    // получить персонажа по id
    public ChatUser getChatUserById(Long id) {
        return chatUserRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Персонаж не найден: " + id));
    }

    public Long getChatUserLevelById(Long id) {
        ChatUser chatUser = chatUserRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Персонаж не найден: " + id));
        return personLevelService.getLevelNumber(chatUser);
    }

    @Transactional(readOnly = true)
    public PublicCharacterProfile publicProfile(String username, Long characterId, Long targetId) {
        assertCharacterOwnedBy(username, characterId);
        ChatUser viewer = chatUserRepository.findById(characterId)
                .orElseThrow(() -> new AccessDeniedException("Нужен активный персонаж"));
        ChatUser target = chatUserRepository.findById(targetId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Персонаж не найден"));
        if (!Objects.equals(viewer.getDistrictId(), target.getDistrictId())) {
            throw new AccessDeniedException("Доступ к данным другого района запрещён");
        }
        return new PublicCharacterProfile(target.getId(), target.getCharacterName(), target.getAvatarUrl(),
                personLevelService.getLevelNumber(target));
    }

    /**
     * Порог XP следующего уровня персонажа (для прогресс-бара на UI).
     */
    public Long getChatUserXpThresholdById(Long id) {
        ChatUser chatUser = chatUserRepository.findById(id)
                .orElseThrow(() -> new RuntimeException("Персонаж не найден: " + id));
        return personLevelService.nextLevelXpThreshold(chatUser);
    }

    // получить персонажа пользователя в конкретном районе
    public ChatUser getChatUserByUserIdAndDistrictId(Long userId, Long districtId) {
        return chatUserRepository.findByUserIdAndDistrictId(userId, districtId)
                .orElseThrow(() -> new RuntimeException(
                        "Персонаж для userId=" + userId + " в районе " + districtId + " не найден"));
    }

    // получить персонажа пользователя в районе (Optional)
    public Optional<ChatUser> findChatUserByUserIdAndDistrictId(Long userId, Long districtId) {
        return chatUserRepository.findByUserIdAndDistrictId(userId, districtId);
    }

    public ChatUser getChatUserByUserNameAndDistrict(String userName, Long districtId) {
        Long userId = userRepository.findByUsername(userName)
                .map(User::getId)
                .orElseThrow(() -> new AccessDeniedException("Пользователь не найден"));
        return chatUserRepository.findByUserIdAndDistrictId(userId, districtId)
                .orElseThrow(() -> new AccessDeniedException(
                        "У пользователя нет персонажа в этом районе"));
    }

    /**
     * Проверяет, что переданный в запросе {@code characterId} принадлежит
     * авторизованному пользователю.
     *
     * <p>Ручки исторически принимают {@code characterId} параметром запроса, а не
     * берут его из {@code Principal}; без такой проверки любой залогиненный игрок
     * мог читать/менять состояние чужого персонажа (IDOR). Разрешён id любого
     * персонажа этого аккаунта (персонажей может быть несколько — по одному на
     * район). Для совместимости разрешён и {@code User.id}, только если он не
     * совпадает с id чужого персонажа.</p>
     *
     * @throws AccessDeniedException если аккаунт не найден, id не указан
     *                               или персонаж принадлежит чужому аккаунту
     */
    public void assertCharacterOwnedBy(String username, Long characterId) {
        if (characterId == null) {
            throw new AccessDeniedException("Персонаж не указан");
        }

        User actor = userRepository.findByUsername(username)
                .orElseThrow(() -> new AccessDeniedException("Пользователь не найден"));
        ChatUser requestedCharacter = chatUserRepository.findById(characterId).orElse(null);
        boolean ownCharacter = requestedCharacter != null
                && Objects.equals(requestedCharacter.getUserId(), actor.getId());
        boolean ownAccountIdWithoutCharacter = characterId.equals(actor.getId()) && requestedCharacter == null;

        if (!ownCharacter && !ownAccountIdWithoutCharacter) {
            log.warn("Отклонён доступ к чужому персонажу: actorId={}, requestedCharacterId={}",
                    actor.getId(), characterId);
            throw new AccessDeniedException("Доступ к чужому персонажу запрещён");
        }
    }

    /**
     * Проверяет, что запрошенный {@code userId} — аккаунт авторизованного
     * пользователя (администратору доступен любой аккаунт).
     *
     * <p>Нужен ручкам онбординга, которые вызываются <b>до</b> появления
     * персонажа: там проверка «персонаж принадлежит мне» неприменима, потому что
     * персонажа ещё нет.</p>
     *
     * @throws AccessDeniedException если id не указан, аккаунт не найден
     *                               или принадлежит другому пользователю
     */
    public void assertAccountIsSelfOrAdmin(String username, Long userId) {
        if (userId == null) {
            throw new AccessDeniedException("Пользователь не указан");
        }

        Long ownUserId = userRepository.findByUsername(username)
                .map(User::getId)
                .orElse(null);

        if (userId.equals(ownUserId) || isAdmin(username)) {
            return;
        }

        log.warn("Отклонён доступ к чужому аккаунту: actor='{}', requestedUserId={}",
                username, userId);
        throw new AccessDeniedException("Доступ к чужому аккаунту запрещён");
    }

    /** Все персонажи района (для админской таблицы). */
    public List<ChatUser> listByDistrict(Long districtId) {
        return chatUserRepository.findByDistrictId(districtId);
    }

    public Optional<ChatUser> findMayorByDistrictId(Long districtId) {
        return chatUserRepository.findFirstByDistrictIdAndCivicRole(districtId, CivicRole.MAYOR);
    }

    /** Сменить роль персонажа (админская панель). Свою роль можно менять,
     *  но нельзя снять последнего администратора района. */
    @Transactional
    public ChatUser updateRole(Long characterId, ChatRole role) {
        return updateCharacterSettings(characterId,
                new CharacterUpdateRequest(role, null, null, null, null, null, null));
    }

    /**
     * Обновить поля персонажа из админской таблицы «Персонажи района».
     * null в запросе означает «не менять».
     * Роль меняется с защитой: нельзя снять последнего администратора района.
     */
    @Transactional
    public ChatUser updateCharacterSettings(Long characterId, CharacterUpdateRequest request) {
        ChatUser character = chatUserRepository.findById(characterId)
                .orElseThrow(() -> new RuntimeException("Персонаж не найден: " + characterId));
        boolean civicRoleChanging = request.civicRole() != null
                && request.civicRole() != character.getCivicRole();
        if (civicRoleChanging) {
            districtRepository.findByIdForUpdate(character.getDistrictId())
                    .orElseThrow(() -> new IllegalArgumentException(
                            "Район не найден: " + character.getDistrictId()));
        }

        if (request.role() != null) {
            boolean downgrade = character.getRole() == ChatRole.ADMIN && request.role() != ChatRole.ADMIN;
            if (downgrade) {
                long otherAdmins = chatUserRepository.findByDistrictId(character.getDistrictId()).stream()
                        .filter(u -> u.getRole() == ChatRole.ADMIN && !u.getId().equals(characterId))
                        .count();
                if (otherAdmins == 0) {
                    throw new IllegalStateException("Нельзя снять последнего администратора района");
                }
            }
            character.setRole(request.role());
        }
        if (request.profession() != null) {
            character.setProfession(request.profession());
        }
        if (request.civicRole() != null && request.civicRole() != character.getCivicRole()) {
            CivicRole previousCivicRole = character.getCivicRole();
            if (request.civicRole() == CivicRole.MAYOR
                    && chatUserRepository.existsByDistrictIdAndCivicRoleAndIdNot(
                    character.getDistrictId(), CivicRole.MAYOR, characterId)) {
                throw new IllegalStateException("В районе уже есть мэр");
            }
            character.setCivicRole(request.civicRole());
            if (previousCivicRole == CivicRole.MAYOR) {
                systemLocationOwnershipService.clearMayorOwnership(character.getDistrictId(), characterId);
            }
            if (request.civicRole() == CivicRole.MAYOR) {
                systemLocationOwnershipService.assignMayorOwnership(character.getDistrictId(), character);
            }
        }
        if (request.coinBalance() != null) {
            character.getWallet().setBalance(request.coinBalance());
        }
        if (request.energy() != null) {
            character.setEnergy(request.energy());
        }
        if (request.rating() != null) {
            character.setRating(request.rating());
        }
        if (request.xpUser() != null) {
            character.setXpUser(request.xpUser());
        }
        return chatUserRepository.save(character);
    }

    /** Является ли персонаж (по username аккаунта) администратором. */
    public boolean isAdmin(String username) {
        return userRepository.findByUsername(username)
                .map(user -> chatUserRepository.existsByUserIdAndRole(user.getId(), ChatRole.ADMIN))
                .orElse(false);
    }

    /** Является ли персонаж администратором или модератором (глобальная роль ChatUser.role). */
    public boolean isStaff(String username) {
        return userRepository.findByUsername(username)
                .map(user -> isPlatformStaff(username)
                        || chatUserRepository.existsByUserIdAndCivicRole(user.getId(), CivicRole.MAYOR))
                .orElse(false);
    }

    public boolean isPlatformStaff(String username) {
        return userRepository.findByUsername(username)
                .map(user -> chatUserRepository.existsByUserIdAndRoleIn(
                        user.getId(), List.of(ChatRole.ADMIN, ChatRole.MODERATOR)))
                .orElse(false);
    }

    public ChatUser getPlatformStaffCharacter(String username) {
        Long userId = userRepository.findByUsername(username)
                .map(User::getId)
                .orElseThrow(() -> new AccessDeniedException("Пользователь не найден"));
        return chatUserRepository.findAllByUserId(userId).stream()
                .filter(character -> character.getRole() == ChatRole.ADMIN
                        || character.getRole() == ChatRole.MODERATOR)
                .findFirst()
                .orElseThrow(() -> new AccessDeniedException("Нет прав сотрудника платформы"));
    }

    /**
     * Выдать персонажу паспорт — одобрение заявки REGISTER_PASSPORT.
     * Единственная точка простановки {@code passportId} и перевода персонажа
     * модуль заявок вызывает её вместо прямого обращения в
     * {@code ChatUserRepository}.
     *
     * @return сохранённый персонаж
     */
    @Transactional
    public ChatUser issuePassport(Long characterId, String passportId) {
        ChatUser character = chatUserRepository.findById(characterId)
                .orElseThrow(() -> new RuntimeException("Персонаж не найден: " + characterId));
        character.setPassportId(passportId);
        log.info("Паспорт выдан: characterId={}, passportId={}", characterId, passportId);
        return chatUserRepository.save(character);
    }

    /** Аккаунт с «боевым» именем администратора автоматически получает роль ADMIN. */
    private boolean isAdminOwnerAccount(String username) {
        return username != null && username.equalsIgnoreCase("joks");
    }

    // создать персонажа для уже существующего User в указанном районе
    @Transactional
    public ChatUser createChatUser(Long userId, CreateChatUserRequest request) {
        // проверяем что User существует
        userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("Пользователь не найден: " + userId));

        // проверяем что у этого User ещё нет персонажа в данном районе
        if (chatUserRepository.existsByUserIdAndDistrictId(userId, request.getDistrictId())) {
            throw new RuntimeException(
                    "У пользователя уже есть персонаж в районе " + request.getDistrictId());
        }

        // проверяем уникальность имени персонажа в рамках района
        if (chatUserRepository.existsByCharacterNameAndDistrictId(
                request.getCharacterName(), request.getDistrictId())) {
            throw new RuntimeException(
                    "Имя персонажа уже занято в районе " + request.getDistrictId());
        }

        // получаем username из User
        String username = userRepository.findById(userId)
                .orElseThrow(() -> new RuntimeException("Пользователь не найден: " + userId))
                .getUsername();

        ChatUser chatUser = new ChatUser();
        chatUser.setUserId(userId);                 // связываем с User по userId
        chatUser.setUsername(username);             // дублируем для WS-уведомлений
        chatUser.setCharacterName(request.getCharacterName());
        chatUser.setDistrictId(request.getDistrictId());
        chatUser.setGender(request.getGender());
        chatUser.setWeight(request.getWeight());
        chatUser.setHeight(request.getHeight());
        chatUser.setBadHabits(request.getBadHabits());
        chatUser.setAvatarUrl(request.getAvatarUrl());
        chatUser.setRole(isAdminOwnerAccount(username) ? ChatRole.ADMIN : ChatRole.USER);  // по умолчанию USER, кроме аккаунта-админа
        chatUser.setRating(0);
        chatUser.setWallet(Wallet.userWallet());
        chatUser.setXpUser(0L);
        chatUser.setEnergy(100);
        chatUser.setProfession(Profession.DVORNIK);
        chatUser.setLastSeen(LocalDateTime.now());
        chatUser.setEnergyLastUpdated(LocalDateTime.now());

        ChatUser saved = chatUserRepository.save(chatUser);

        return saved;
    }

    // топ персонажей по рейтингу
    public List<CharacterRankingEntry> getTopChatUsers(Long districtId) {
        return chatUserRepository.findByDistrictIdOrderByRatingDesc(districtId).stream()
                .map(user -> new CharacterRankingEntry(user.getId(), user.getCharacterName(), user.getAvatarUrl(), user.getRating()))
                .toList();
    }

    /** Имя персонажа по его id (Optional, если персонаж не найден). */
    public Optional<String> findCharacterNameById(Long characterId) {
        return chatUserRepository.findById(characterId).map(ChatUser::getCharacterName);
    }

    /**
     * Сколько персонажей района виделись после указанного момента
     * (используется для расчёта кворума выборов).
     */
    public long countSeenInDistrictAfter(Long districtId, LocalDateTime since) {
        return chatUserRepository.countByDistrictIdAndLastSeenAfter(districtId, since);
    }

}
