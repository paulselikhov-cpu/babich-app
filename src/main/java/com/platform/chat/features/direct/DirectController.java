package com.platform.chat.features.direct;

import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.security.Principal;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/direct")
@RequiredArgsConstructor
class DirectController {
    record OpenRequest(long targetId) {}
    record SendRequest(UUID clientMessageId, String content, Long replyToId) {}
    record RemoveRequest(List<Long> ids) {}
    record ForwardRequest(long targetId, List<DirectService.ForwardItem> items) {}
    record ReadRequest(long through) {}

    private final DirectService direct;

    @ExceptionHandler(ResponseStatusException.class)
    ResponseEntity<Map<String, String>> status(ResponseStatusException error) {
        return ResponseEntity.status(error.getStatusCode()).body(Map.of("message", error.getReason()));
    }

    @GetMapping
    DirectService.Page<DirectService.Conversation> list(Principal principal, @RequestParam long characterId,
            @RequestParam(required = false) Long cursor, @RequestParam(defaultValue = "") String q) {
        return direct.list(principal.getName(), characterId, cursor, q);
    }

    @PostMapping
    DirectService.Opened open(Principal principal, @RequestParam long characterId, @RequestBody OpenRequest request) {
        return direct.open(principal.getName(), characterId, request.targetId());
    }

    @GetMapping("/unread")
    DirectService.Unread unread(Principal principal, @RequestParam long characterId) {
        return direct.totalUnread(principal.getName(), characterId);
    }

    @GetMapping("/{id}")
    DirectService.Conversation detail(Principal principal, @RequestParam long characterId, @PathVariable long id) {
        return direct.detail(principal.getName(), characterId, id);
    }

    @GetMapping("/{id}/messages")
    DirectService.Page<DirectService.Message> history(Principal principal, @RequestParam long characterId, @PathVariable long id,
            @RequestParam(required = false) Long before, @RequestParam(required = false) Long after) {
        return direct.history(principal.getName(), characterId, id, before, after);
    }

    @PostMapping("/{id}/messages")
    DirectService.Message send(Principal principal, @RequestParam long characterId, @PathVariable long id,
                               @RequestBody SendRequest request) {
        return direct.send(principal.getName(), characterId, id, request.clientMessageId(), request.content(), request.replyToId());
    }

    @PostMapping("/{id}/messages/delete")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(Principal principal, @RequestParam long characterId, @PathVariable long id, @RequestBody RemoveRequest request) {
        direct.remove(principal.getName(), characterId, id, request.ids());
    }

    @PostMapping("/{id}/messages/forward")
    DirectService.Opened forward(Principal principal, @RequestParam long characterId, @PathVariable long id,
                                 @RequestBody ForwardRequest request) {
        return direct.forward(principal.getName(), characterId, id, request.targetId(), request.items());
    }

    @PostMapping("/{id}/read")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void read(Principal principal, @RequestParam long characterId, @PathVariable long id, @RequestBody ReadRequest request) {
        direct.markRead(principal.getName(), characterId, id, request.through());
    }
}
