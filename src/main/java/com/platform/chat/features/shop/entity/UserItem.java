package com.platform.chat.features.shop.entity;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
@Entity
@Table(name = "user_items", uniqueConstraints = @UniqueConstraint(
        name = "uq_user_items_character_catalog_item",
        columnNames = {"character_id", "catalog_item_id"}
))
public class UserItem {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "character_id", nullable = false)
    private ChatUser character;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "catalog_item_id", nullable = false)
    private CatalogItem catalogItem;

    @Column(nullable = false)
    private Long quantity;
}
