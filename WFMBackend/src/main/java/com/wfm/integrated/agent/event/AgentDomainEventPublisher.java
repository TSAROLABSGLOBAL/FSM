package com.wfm.integrated.agent.event;

import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Component;

@Component
public class AgentDomainEventPublisher {

    private final ApplicationEventPublisher publisher;

    public AgentDomainEventPublisher(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    public void recommendationGenerated(AgentRecommendationGeneratedEvent event) {
        publisher.publishEvent(event);
    }
}
