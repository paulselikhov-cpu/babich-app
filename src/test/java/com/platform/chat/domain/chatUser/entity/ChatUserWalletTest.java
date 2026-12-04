package com.platform.chat.domain.chatUser.entity;

import com.platform.chat.domain.wallet.entity.Wallet;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ChatUserWalletTest {

    @Test
    void acceptsOnlyUserWallets() {
        ChatUser character = new ChatUser();
        Wallet wallet = Wallet.userWallet();

        character.setWallet(wallet);

        assertThat(character.getWallet()).isSameAs(wallet);
        assertThatThrownBy(() -> character.setWallet(Wallet.locationWallet()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
