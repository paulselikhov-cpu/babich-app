package com.platform.chat.features.worldTravel;

import com.platform.chat.domain.chatUser.service.ChatUserService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.security.Principal;
import java.util.UUID;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class TravelController {
    private final ChatUserService characters;
    private final TravelService travel;

    record PreviewRequest(@Positive long targetPlaceId, @PositiveOrZero long version) {}
    record StartRequest(@Positive long targetPlaceId, @PositiveOrZero long version, @NotNull UUID requestId) {}
    record EnterRequest(@NotNull VisitCommand.Kind kind, @Positive long targetId, @PositiveOrZero long version, @NotNull UUID requestId) {}
    record ExitRequest(@PositiveOrZero long version, @NotNull UUID requestId) {}
    record RoomRequest(@Positive long locationId, @Positive long roomId, @PositiveOrZero Long previousVersion) {}
    record RoomConfirmation(long visitVersion) {}

    @GetMapping("/position")
    public TravelService.Position position(Principal principal, @RequestParam Long characterId) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return travel.position(characterId);
    }

    @PostMapping("/journeys/preview")
    public TravelService.Preview preview(Principal principal, @RequestParam Long characterId,
                                         @Valid @RequestBody PreviewRequest request) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return travel.preview(characterId, request.targetPlaceId(), request.version());
    }

    @PostMapping("/journeys")
    public TravelService.Position start(Principal principal, @RequestParam Long characterId,
                                        @Valid @RequestBody StartRequest request) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return travel.depart(characterId, request.targetPlaceId(), request.version(), request.requestId());
    }

    @PostMapping("/visits/enter")
    public TravelService.Position enter(Principal principal, @RequestParam Long characterId,
                                        @Valid @RequestBody EnterRequest request) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        if (request.kind() == VisitCommand.Kind.EXIT) {
            throw new org.springframework.web.server.ResponseStatusException(org.springframework.http.HttpStatus.BAD_REQUEST);
        }
        return travel.visit(characterId, request.version(), request.requestId(), request.kind(), request.targetId());
    }

    @PostMapping("/visits/exit")
    public TravelService.Position exit(Principal principal, @RequestParam Long characterId,
                                       @Valid @RequestBody ExitRequest request) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return travel.visit(characterId, request.version(), request.requestId(), VisitCommand.Kind.EXIT, null);
    }

    @PostMapping("/visits/room")
    public RoomConfirmation room(Principal principal, @RequestParam Long characterId,
                                 @Valid @RequestBody RoomRequest request) {
        characters.assertCharacterOwnedBy(principal.getName(), characterId);
        return new RoomConfirmation(travel.enterRoom(characterId, request.locationId(), request.roomId(), request.previousVersion()));
    }
}
