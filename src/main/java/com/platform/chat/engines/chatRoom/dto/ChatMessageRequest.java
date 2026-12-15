package com.platform.chat.engines.chatRoom.dto;

import lombok.Data;

@Data
public class ChatMessageRequest {
    private String roomId;
    private String locationId;
    private Long visitVersion;
    private java.util.UUID clientMessageId;
    private String content;
    private Long replyToId;
}
