package com.exchange.platform.data.client;

import org.springframework.cloud.openfeign.FeignClient;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import com.exchange.platform.data.client.dto.StrategyCandidateInspection;
import com.fasterxml.jackson.databind.JsonNode;

/** The existing data-service transport with a check-specific timeout; old BUILTIN calls keep their policy. */
@FeignClient(name = "${task-handler.service-name:task-handler}", contextId = "strategyCandidateClient",
    url = "${task-handler.base-url:http://localhost:8000}", path = "/api/v1",
    configuration = StrategyCandidateClient.CheckConfiguration.class)
public interface StrategyCandidateClient {
    /** Two five-second isolated operations plus bounded protocol work, with explicit scoped authorization. */
    @PostMapping("/research/strategy-implementations/candidate-checks")
    JsonNode inspectStrategyCandidate(@RequestHeader("X-Strategy-Check-Key") String capability,
            @RequestBody StrategyCandidateInspection request);

    /** Fixed server-owned single-file development resources; no candidate execution or paths. */
    @GetMapping("/research/strategy-implementations/development-resources/{kind}")
    byte[] getStrategyDevelopmentResource(@RequestHeader("X-Strategy-Check-Key") String capability,
            @PathVariable("kind") String kind);

    /** Isolated Feign child-context configuration; it is deliberately not a global component. */
    class CheckConfiguration {
        /** This client owns its timeout policy instead of inheriting unrelated Feign default properties. */
        @Bean
        public org.springframework.cloud.openfeign.clientconfig.FeignClientConfigurer strategyCheckConfigurer() {
            return new org.springframework.cloud.openfeign.clientconfig.FeignClientConfigurer() {
                @Override
                public boolean inheritParentConfiguration() {
                    return false;
                }
            };
        }

        /** A wall-bound check must not inherit the old static check's subsecond timeout. */
        @Bean
        public feign.Request.Options strategyCheckOptions() {
            return new feign.Request.Options(1, java.util.concurrent.TimeUnit.SECONDS,
                12, java.util.concurrent.TimeUnit.SECONDS, false);
        }
    }
}
