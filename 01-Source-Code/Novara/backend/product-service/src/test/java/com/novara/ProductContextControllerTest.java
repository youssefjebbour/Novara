package com.novara;

import com.novara.api.ProductContextController;
import java.util.*;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ProductContextControllerTest {
  private final JdbcTemplate db=mock(JdbcTemplate.class);
  private final Map<String,Object> product=Map.of("id",10L,"name","USB-C Power Adapter","sku","NV-ACC-CHG");

  @Test void broadShoppingRequestGetsCatalogWithoutKeywordFilter() {
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(new ArrayList<>(List.of(product)));
    when(db.queryForList(anyString())).thenReturn(List.of(product));
    var result=new ProductContextController(db).search("i wanna do some shopping show me some of your products",true,null);
    assertEquals(List.of(product),result.get("products"));
    assertEquals(List.of(product),result.get("browseProducts"));
    verify(db).queryForList(argThat((String sql)->!sql.contains(" LIKE ")),any(Object[].class));
    verify(db).queryForList(contains("p.active=1 AND i.quantity>0"));
  }

  @Test void unknownNamedProductKeepsAlternativesSeparate() {
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(new ArrayList<>());
    when(db.queryForList(anyString())).thenReturn(List.of(product));
    var result=new ProductContextController(db).search("Do you have an imaginary flux capacitor?",true,null);
    assertEquals(List.of(),result.get("products"));
    assertEquals(List.of(product),result.get("browseProducts"));
  }

  @Test void selectedProductDoesNotLoadUnrelatedSuggestions() {
    when(db.queryForList(anyString(),any(Object[].class))).thenReturn(new ArrayList<>(List.of(product)));
    var result=new ProductContextController(db).search("Describe this product",false,10L);
    assertEquals(List.of(product),result.get("products"));
    assertEquals(List.of(),result.get("browseProducts"));
    verify(db,never()).queryForList(anyString());
  }
}
