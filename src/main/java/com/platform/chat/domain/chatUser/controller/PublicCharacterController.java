package com.platform.chat.domain.chatUser.controller;

import com.platform.chat.domain.chatUser.dto.PublicCharacterProfile;
import com.platform.chat.domain.chatUser.service.ChatUserService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

@RestController
@RequiredArgsConstructor
class PublicCharacterController {
    private final ChatUserService characters;

    @GetMapping("/api/characters/{id}/profile")
    PublicCharacterProfile profile(@PathVariable Long id, @RequestParam Long characterId, Principal principal) {
        return characters.publicProfile(principal.getName(), characterId, id);
    }
}
