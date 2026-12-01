package com.platform.bootstrap;

import com.platform.auth.entity.User;
import com.platform.auth.repository.UserRepository;
import com.platform.chat.domain.chatUser.dto.CreateChatUserRequest;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import com.platform.chat.domain.district.entity.District;
import com.platform.chat.domain.district.repository.DistrictRepository;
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

@Component
@Profile("!prod")
@RequiredArgsConstructor
@Slf4j
public class DevelopmentAccountInitializer implements ApplicationRunner {
    private static final String USERNAME = "joks";
    private static final String EMAIL = "joks@local.test";
    private static final String CHARACTER_NAME = "Павел";
    private static final String DISTRICT_CODE = "CENTRAL";

    private final Environment environment;
    private final UserRepository userRepository;
    private final ChatUserRepository chatUserRepository;
    private final DistrictRepository districtRepository;
    private final ChatUserService chatUserService;
    private final PasswordEncoder passwordEncoder;

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        String password = environment.getProperty("JOKS_DEFAULT_PASSWORD");
        if (!StringUtils.hasText(password)) {
            log.info("Default development account skipped: JOKS_DEFAULT_PASSWORD is not set");
            return;
        }

        District district = districtRepository.findByCode(DISTRICT_CODE)
                .orElseThrow(() -> new IllegalStateException(
                        "Default development account requires the CENTRAL district"));
        User user = userRepository.findByUsername(USERNAME)
                .orElseGet(() -> createUser(password));
        if (!passwordEncoder.matches(password, user.getPassword())) {
            user.setPassword(passwordEncoder.encode(password));
            userRepository.save(user);
        }

        if (!chatUserRepository.existsByUserIdAndDistrictId(user.getId(), district.getId())) {
            CreateChatUserRequest request = new CreateChatUserRequest();
            request.setCharacterName(CHARACTER_NAME);
            request.setDistrictId(district.getId());
            chatUserService.createChatUser(user.getId(), request);
        }

        log.info("Default development account and character are ready");
    }

    private User createUser(String password) {
        if (userRepository.existsByEmail(EMAIL)) {
            throw new IllegalStateException("Cannot create default development account: email is already in use");
        }

        User user = new User();
        user.setUsername(USERNAME);
        user.setEmail(EMAIL);
        user.setPassword(passwordEncoder.encode(password));
        return userRepository.save(user);
    }
}
