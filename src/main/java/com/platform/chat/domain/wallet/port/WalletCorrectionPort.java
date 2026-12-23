package com.platform.chat.domain.wallet.port;

public interface WalletCorrectionPort {
    void setBalance(Long cityId, Long walletId, Long objectId, long balance);
}
