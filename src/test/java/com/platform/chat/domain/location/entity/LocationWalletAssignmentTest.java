package com.platform.chat.domain.location.entity;

import com.platform.chat.domain.wallet.entity.Wallet;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocationWalletAssignmentTest {

    @Test
    void acceptsOnlyLocationWallets() {
        Location location = new Location();
        Wallet wallet = Wallet.locationWallet();

        location.setWallet(wallet);

        assertThat(location.getWallet()).isSameAs(wallet);
        assertThatThrownBy(() -> location.setWallet(Wallet.userWallet()))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
