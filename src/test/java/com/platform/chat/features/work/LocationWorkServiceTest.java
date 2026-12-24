package com.platform.chat.features.work;

import com.platform.chat.domain.chatUser.entity.ChatUser;
import com.platform.chat.domain.chatUser.repository.ChatUserRepository;
import com.platform.chat.domain.chatUser.service.EnergyService;
import com.platform.chat.domain.city.entity.City;
import com.platform.chat.domain.city.repository.CityRepository;
import com.platform.chat.domain.city.service.CityMapChanges;
import com.platform.chat.domain.city.service.MayorActivity;
import com.platform.chat.domain.location.entity.Location;
import com.platform.chat.domain.location.entity.LocationUser;
import com.platform.chat.domain.location.enums.LocationType;
import com.platform.chat.domain.location.enums.LocationUserRole;
import com.platform.chat.domain.location.port.LocationVisitPolicy;
import com.platform.chat.domain.location.repository.LocationRepository;
import com.platform.chat.domain.location.repository.LocationUserRepository;
import com.platform.chat.domain.location.service.LocationRoles;
import com.platform.chat.domain.wallet.entity.Wallet;
import com.platform.chat.domain.wallet.entity.WalletType;
import com.platform.chat.domain.worldMap.BuildingRepository;
import com.platform.chat.domain.worldMap.MapLayoutCatalog;
import com.platform.chat.engines.economy.repository.EconomyCommandReceiptRepository;
import com.platform.chat.engines.economy.service.CoinService;
import com.platform.chat.engines.economy.service.EconomyCommands;
import com.platform.chat.engines.economy.service.WalletLedger;
import com.platform.chat.features.work.service.LocationWorkService;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.access.AccessDeniedException;
import tools.jackson.databind.json.JsonMapper;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LocationWorkServiceTest {
    @Test
    void employeeCanTapAsSoonAsTheyJoinAndLosesAccessAfterRemoval() {
        var locations = mock(LocationRepository.class);
        var members = mock(LocationUserRepository.class);
        var characters = mock(ChatUserRepository.class);
        var visits = mock(LocationVisitPolicy.class);
        var coins = mock(CoinService.class);
        var commands = new EconomyCommands(characters, mock(EconomyCommandReceiptRepository.class), JsonMapper.builder().build());
        var roles = new LocationRoles(members, locations, mock(ApplicationEventPublisher.class));
        var work = new LocationWorkService(locations, members, roles, visits, characters, new EnergyService(characters),
                coins, commands, mock(WalletLedger.class), mock(MayorActivity.class), mock(CityMapChanges.class),
                mock(BuildingRepository.class), mock(MapLayoutCatalog.class), mock(CityRepository.class));

        var city = new City();
        city.setId(1L);
        var location = new Location();
        location.setId(2L);
        location.setCity(city);
        location.setType(LocationType.BUSINESS);
        var wallet = mock(Wallet.class);
        when(wallet.getId()).thenReturn(3L);
        when(wallet.getWalletType()).thenReturn(WalletType.LOCATION_WALLET);
        location.setWallet(wallet);

        var actor = new ChatUser();
        actor.setId(4L);
        actor.setCityId(city.getId());
        actor.setEnergy(100);
        var employee = new LocationUser();
        employee.setCharacter(actor);
        employee.setLocation(location);
        employee.setRole(LocationUserRole.EMPLOYEE);

        when(locations.findById(location.getId())).thenReturn(Optional.of(location));
        when(locations.lockById(location.getId())).thenReturn(Optional.of(location));
        when(characters.findById(actor.getId())).thenReturn(Optional.of(actor));
        when(characters.findByIdForUpdate(actor.getId())).thenReturn(Optional.of(actor));
        when(visits.currentVisit(actor.getId())).thenReturn(new LocationVisitPolicy.VisitSnapshot(location.getId(), null, 1L));
        when(members.findByLocationIdAndCharacterId(location.getId(), actor.getId())).thenReturn(Optional.of(employee));

        assertThat(work.overview(location.getId(), actor.getId()).canTap()).isTrue();
        var tap = work.tap(location.getId(), actor.getId(), UUID.randomUUID());
        assertThat(tap.wages()).isEqualTo(1);
        assertThat(tap.proceeds()).isEqualTo(19);
        assertThat(tap.energy()).isEqualTo(95);
        verify(coins).issueAtLocation(actor, wallet.getId(), location.getId(), 1L, 19L);

        when(members.findByLocationIdAndCharacterId(location.getId(), actor.getId())).thenReturn(Optional.empty());
        assertThatThrownBy(() -> work.tap(location.getId(), actor.getId(), UUID.randomUUID()))
                .isInstanceOf(AccessDeniedException.class);
    }
}
