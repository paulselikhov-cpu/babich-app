package com.platform.chat.features.mayorEngine.listeners;

import com.platform.chat.engines.domainEvent.events.ApplicationResolvedEvent;
import com.platform.chat.engines.application.entity.Application;
import com.platform.chat.engines.application.repository.ApplicationRepository;
import com.platform.chat.features.mayorEngine.service.MayorEngineService;
import lombok.RequiredArgsConstructor;
import org.springframework.modulith.events.ApplicationModuleListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MayorApplicationResolvedListener {

    private final MayorEngineService mayorEngineService;
    private final ApplicationRepository applicationRepository;

    @ApplicationModuleListener
    public void onApplicationResolved(ApplicationResolvedEvent event) {
        Application application = applicationRepository.findById(event.getApplicationId())
                .orElseThrow(() -> new IllegalStateException(
                        "Не найдена обработанная заявка: " + event.getApplicationId()));
        mayorEngineService.recordMayorApplicationResolution(event, application);
    }
}
