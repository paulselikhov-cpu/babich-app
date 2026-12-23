package com.platform.chat.domain.location.port;

import java.util.Optional;

public interface LocationAccountDirectory {
    Optional<Long> taxReceiptsWalletId(Long cityId);
}
