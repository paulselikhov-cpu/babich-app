package com.platform.chat.engines.economy.service;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.engines.economy.entity.EconomyCommandReceipt;
import com.platform.chat.engines.economy.repository.EconomyCommandReceiptRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.ObjectMapper;

import java.util.UUID;
import java.util.function.Function;

@Service
@RequiredArgsConstructor
public class EconomyCommands {
    private final ChatUserRepository characters;
    private final EconomyCommandReceiptRepository receipts;
    private final ObjectMapper json;

    @Transactional(propagation = Propagation.MANDATORY)
    public <T> T execute(Long characterId, UUID requestId, String fingerprint, Class<T> resultType,
                         Function<ChatUser, T> command) {
        ChatUser actor = characters.findByIdForUpdate(characterId)
                .orElseThrow(() -> new IllegalArgumentException("Персонаж не найден"));
        var previous = receipts.findByCharacterIdAndRequestId(characterId, requestId);
        if (previous.isPresent()) {
            var receipt = previous.get();
            if (!receipt.getFingerprint().equals(fingerprint)) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "Ключ команды уже использован");
            }
            return json.readValue(receipt.getResponse(), resultType);
        }

        T result = command.apply(actor);
        receipts.save(new EconomyCommandReceipt(characterId, requestId, fingerprint, json.writeValueAsString(result)));
        return result;
    }
}
