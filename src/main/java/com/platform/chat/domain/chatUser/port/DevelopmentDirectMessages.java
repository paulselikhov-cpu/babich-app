package com.platform.chat.domain.chatUser.port;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import java.util.UUID;

public interface DevelopmentDirectMessages {
    void seedDevelopmentMessage(ChatUser sender, long recipientId, UUID key, String content);
}
