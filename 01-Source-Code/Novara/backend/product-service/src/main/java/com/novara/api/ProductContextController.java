package com.novara.api;

import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/internal/products/context")
public class ProductContextController {
  private final JdbcTemplate db;
  public ProductContextController(JdbcTemplate db){this.db=db;}
  @GetMapping
  public Map<String,Object> search(@RequestParam(defaultValue="") String q,@RequestParam(defaultValue="false") boolean customer,@RequestParam(required=false) Long productId){
    if(q.length()>2000)throw ApiException.bad("Search query too long");
    var terms=Arrays.stream(q.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}_-]+")).filter(t->t.length()>2&&!Set.of("the","and","for","what","which","this","with","about","show","please","product","products","have","does","tell","price","stock","wanna","want","would","like","some","your","you","our","can","could","shopping","shop","browse","browsing","buy","list","see","sell","selling","available","offer","offers","anything","something","items","catalog","catalogue","selection","looking","recommend","recommendations").contains(t)).distinct().limit(12).toList();
    String base="SELECT p.id,p.name,p.sku,p.description,p.specifications,p.price,p.active,c.name category,i.quantity availableStock,i.low_stock_threshold lowStockThreshold FROM products p JOIN categories c ON c.id=p.category_id JOIN inventory i ON i.product_id=p.id WHERE ";
    var args=new ArrayList<Object>();String filter=customer?"p.active=1":"1=1";
    if(productId!=null){filter+=" AND p.id=?";args.add(productId);}
    else if(!terms.isEmpty()){
      var matches=new ArrayList<String>();
      for(var term:terms){matches.add("LOWER(CONCAT(p.name,' ',p.sku,' ',c.name,' ',p.description,' ',p.specifications)) LIKE ?");args.add("%"+term.replace("%","\\%").replace("_","\\_")+"%");}
      filter+=" AND ("+String.join(" OR ",matches)+")";
    }
    args.add(q.toLowerCase(Locale.ROOT));args.add(q.toLowerCase(Locale.ROOT));
    var rows=db.queryForList(base+filter+" ORDER BY (LOCATE(LOWER(p.sku),?)>0) DESC,(LOCATE(LOWER(p.name),?)>0) DESC,p.id LIMIT 60",args.toArray());
    String normalized=q.toLowerCase(Locale.ROOT);
    rows.sort(Comparator.<Map<String,Object>>comparingInt(p->score(p,terms,normalized)).reversed().thenComparingLong(p->((Number)p.get("id")).longValue()));
    var selected=rows.stream().limit(12).toList();
    // Keep broad shopping requests useful even when conversational words match no catalog text.
    // Alternatives are separate so an unavailable named product is never presented as a match.
    var browse=customer&&productId==null?db.queryForList(base+"p.active=1 AND i.quantity>0 ORDER BY p.featured DESC,p.id LIMIT 12"):List.<Map<String,Object>>of();
    return Map.of("query",q,"capturedAt",java.time.Instant.now(),"products",selected,"browseProducts",browse,"matchCountWithinLimit",rows.size(),"truncated",rows.size()>12,"instruction","For broad shopping or catalog requests, list names from browseProducts (or products for staff). No pictures are required. For a specific product, use products; if empty, say no exact match was found and optionally offer browseProducts as alternatives, never as matching results. Clarify ambiguous specific references, not general requests to browse. All supplied records are current backend facts.");
  }
  private int score(Map<String,Object> p,List<String> terms,String q){String name=p.get("name").toString().toLowerCase(Locale.ROOT),sku=p.get("sku").toString().toLowerCase(Locale.ROOT);int score=q.contains(sku)?1000:0;if(q.contains(name))score+=800;for(var t:terms){if(name.contains(t))score+=20;if(sku.contains(t))score+=40;}return score;}
}
