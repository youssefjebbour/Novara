package com.novara.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.novara.api.Requests;
import com.novara.domain.Model.*;
import com.novara.domain.Repositories.*;
import java.util.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.*;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
public class ProductSeed implements ApplicationRunner {

  private final Categories categories;
  private final Products products;
  private final CatalogService catalog;
  private final ObjectMapper json;
  private final boolean enabled;

  public ProductSeed(
    Categories c,
    Products p,
    CatalogService s,
    ObjectMapper j,
    @Value("${app.seed}") boolean e
  ) {
    categories = c;
    products = p;
    catalog = s;
    json = j;
    enabled = e;
  }

  @Transactional
  public void run(ApplicationArguments args) throws Exception {
    if (!enabled || categories.count() > 0) return;
    var ids = new LinkedHashMap<String, Long>();
    for (String name : List.of("Monitors", "Laptops", "Keyboards", "Audio", "Mice", "Accessories")) {
      Category c = new Category();
      c.name = name;
      c.slug = name.toLowerCase();
      ids.put(name, categories.save(c).id);
    }
    for (var p : json.readTree(new ClassPathResource("catalog-seed.json").getInputStream())) {
      var imgs = new ArrayList<String>();
      p.get("images").forEach(x -> imgs.add(x.asText()));
      var v = catalog.save(
        null,
        new Requests.ProductInput(
          p.get("sku").asText(),
          p.get("name").asText(),
          p.get("description").asText(),
          p.get("price").decimalValue(),
          p.get("compareAtPrice").isNull() ? null : p.get("compareAtPrice").decimalValue(),
          ids.get(p.get("category").asText()),
          true,
          p.get("featured").asBoolean(),
          p.get("specifications").asText(),
          imgs
        )
      );
      catalog.move(
        products.lock(v.id()).orElseThrow(),
        p.get("stock").asInt() + 20,
        "Opening warehouse stock",
        null,
        null
      );
    }
  }
}
