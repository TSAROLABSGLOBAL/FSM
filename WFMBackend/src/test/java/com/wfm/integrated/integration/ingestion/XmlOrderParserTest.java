package com.wfm.integrated.integration.ingestion;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class XmlOrderParserTest {

  private final XmlOrderParser parser = new XmlOrderParser();

    @Test
    void parseServiceOrder_extractsCategory() {
        String xml =
                """
                <ServiceFeasibilityRequest>
                  <id>SA2055503</id>
                  <category>FiberFeasibility</category>
                </ServiceFeasibilityRequest>
                """;
        var parsed = parser.parseServiceOrder(xml);
        assertThat(parsed.get("category")).isEqualTo("FiberFeasibility");
        assertThat(parsed.get("id")).isEqualTo("SA2055503");
    }
}
