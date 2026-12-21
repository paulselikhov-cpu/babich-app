package com.platform.chat.features.social;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;

@RestController
@RequiredArgsConstructor
class SocialController {
    private final SocialService social;

    @GetMapping("/api/friends/{targetId}/relationship")
    SocialService.State relationship(@PathVariable long targetId, @RequestParam long characterId, Principal principal) {
        return social.state(principal.getName(), characterId, targetId);
    }

    @PostMapping("/api/friends/{targetId}/{action}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void change(@PathVariable long targetId, @PathVariable SocialService.Action action,
                @RequestParam long characterId, Principal principal) {
        social.change(principal.getName(), characterId, targetId, action);
    }

    @GetMapping("/api/friends/requests")
    SocialService.Requests requests(@RequestParam long characterId, @RequestParam(required = false) String cursor,
                                    Principal principal) {
        return social.requests(principal.getName(), characterId, cursor);
    }

    @GetMapping("/api/friends")
    SocialService.Page<SocialService.Friend> friends(@RequestParam long characterId,
            @RequestParam(defaultValue = "") String q, @RequestParam(required = false) String cursor, Principal principal) {
        return social.friends(principal.getName(), characterId, q, cursor);
    }

    @PostMapping("/api/locations/{locationId}/members/friends/{targetId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void addFriendToLocation(@PathVariable long locationId, @PathVariable long targetId,
                             @RequestParam long characterId, Principal principal) {
        social.addFriendToLocation(principal.getName(), characterId, locationId, targetId);
    }

    @GetMapping("/api/locations/{locationId}/visitors")
    SocialService.Visitors visitors(@PathVariable long locationId,
            @RequestParam(defaultValue = "false") boolean friendsOnly, @RequestParam long characterId,
            @RequestParam(defaultValue = "") String q, @RequestParam(required = false) String cursor, Principal principal) {
        return social.visitors(principal.getName(), characterId, locationId, q, cursor, friendsOnly);
    }
}
