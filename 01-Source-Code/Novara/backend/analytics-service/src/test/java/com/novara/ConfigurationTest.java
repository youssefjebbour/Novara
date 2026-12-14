package com.novara;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.yaml.snakeyaml.Yaml;

class ConfigurationTest {

  @Test
  void configurationParsesAndUsesExplicitNacosNamespace() throws Exception {
    try (var input = getClass().getResourceAsStream("/application.yml")) {
      assertNotNull(input);
      Map<String, Object> root = new Yaml().load(input);
      Map spring = (Map) root.get("spring"),
        cloud = (Map) spring.get("cloud"),
        nacos = (Map) cloud.get("nacos");
      assertEquals("novara-ms", ((Map) nacos.get("discovery")).get("namespace"));
      assertEquals("novara-ms", ((Map) nacos.get("config")).get("namespace"));
    }
  }
}
