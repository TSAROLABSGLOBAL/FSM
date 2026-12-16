package com.wfm.integrated.testsupport;

import com.wfm.integrated.config.WfmIntegrationConfiguration;
import com.wfm.integrated.security.JwtProperties;
import com.wfm.integrated.security.JwtService;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;

/** Shared beans for {@code @WebMvcTest} after Spring Boot 3.5 security slice changes. */
@TestConfiguration
@ActiveProfiles("test")
@Import({WfmIntegrationConfiguration.class, JwtService.class})
@EnableConfigurationProperties(JwtProperties.class)
@TestPropertySource(
        properties = {
            "wfm.jwt.secret-key=test-secret-key-min-32-chars-long!!",
            "wfm.jwt.algorithm=HS256",
            "wfm.jwt.access-token-expire-minutes=60",
            "wfm.vision.demo-mode=true",
            "wfm.vision.photo-storage-dir=build/wfm-vision-test-photos"
        })
public class WebMvcTestSupport {}
