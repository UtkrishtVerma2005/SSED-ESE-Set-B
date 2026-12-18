package edu.lab.food;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class MenuController {
  private static final Logger log = LoggerFactory.getLogger(MenuController.class);
  private static final long MAX_SIMULATED_DELAY_MS = 15000L;

  private final List<Map<String, Object>> menu = new CopyOnWriteArrayList<>(List.of(
      Map.of("id", 1, "name", "Margherita Pizza", "price", 249),
      Map.of("id", 2, "name", "Veg Burger", "price", 129),
      Map.of("id", 3, "name", "Pasta Alfredo", "price", 199)));
  private final List<Map<String, Object>> fallbackOrders = new CopyOnWriteArrayList<>();
  private final JdbcTemplate jdbcTemplate;
  private final ObjectMapper objectMapper;

  public MenuController(ObjectProvider<JdbcTemplate> jdbcProvider, ObjectMapper objectMapper) {
    this.jdbcTemplate = jdbcProvider.getIfAvailable();
    this.objectMapper = objectMapper;
  }

  /** Returns the demo menu with optional controlled latency/error parameters for monitoring tests. */
  @GetMapping("/menu")
  public List<Map<String, Object>> menu(
      @RequestParam(name = "delayMs", required = false, defaultValue = "0") long delayMs,
      @RequestParam(name = "fail", required = false, defaultValue = "false") boolean fail) {
    if (delayMs > 0) {
      try {
        Thread.sleep(Math.min(delayMs, MAX_SIMULATED_DELAY_MS));
      } catch (InterruptedException ex) {
        Thread.currentThread().interrupt();
      }
    }
    if (fail) {
      throw new ResponseStatusException(
          HttpStatus.INTERNAL_SERVER_ERROR, "Simulated server error on /api/menu");
    }
    return menu;
  }

  /** Accepts a demo order and persists it to MySQL when available. */
  @PostMapping("/orders")
  public Map<String, Object> order(@RequestBody(required = false) Map<String, Object> body) {
    String orderId = "FOOD-" + System.currentTimeMillis();
    Object items = body != null ? body.getOrDefault("items", List.of()) : List.of();
    boolean persisted = persistOrder(orderId, items);

    Map<String, Object> response = new LinkedHashMap<>();
    response.put("message", "Demo order received");
    response.put("orderId", orderId);
    response.put("items", items);
    response.put("storage", persisted ? "mysql" : "memory");
    if (!persisted) {
      fallbackOrders.add(response);
    }
    return response;
  }

  /** Lists recorded demo orders from MySQL (or in-memory fallback if DB is unreachable). */
  @GetMapping("/orders")
  public List<Map<String, Object>> orders() {
    if (jdbcTemplate != null) {
      try {
        ensureOrdersTable();
        return jdbcTemplate.queryForList(
            "SELECT order_id AS orderId, items_summary AS items, created_at AS createdAt "
                + "FROM demo_orders ORDER BY id DESC LIMIT 50");
      } catch (Exception ex) {
        log.warn("Unable to query MySQL demo_orders, returning fallback orders: {}", ex.getMessage());
      }
    }
    return fallbackOrders;
  }

  /** Controlled HTTP 500 endpoint for demonstrating 5xx rate metrics in Prometheus/Grafana. */
  @GetMapping("/simulate-error")
  public Map<String, Object> simulateError() {
    throw new ResponseStatusException(
        HttpStatus.INTERNAL_SERVER_ERROR, "Simulated HTTP 500 error for monitoring verification");
  }

  /** Reports API health along with MySQL connectivity status. */
  @GetMapping("/health")
  public Map<String, String> health() {
    return Map.of("status", "ok", "database", checkDatabase());
  }

  private boolean persistOrder(String orderId, Object items) {
    if (jdbcTemplate == null) {
      return false;
    }
    try {
      ensureOrdersTable();
      String serialized = serializeItems(items);
      jdbcTemplate.update(
          "INSERT INTO demo_orders (order_id, items_summary) VALUES (?, ?)", orderId, serialized);
      return true;
    } catch (Exception ex) {
      log.warn("Could not persist order {} to MySQL: {}", orderId, ex.getMessage());
      return false;
    }
  }

  private void ensureOrdersTable() {
    jdbcTemplate.execute(
        "CREATE TABLE IF NOT EXISTS demo_orders ("
            + "id BIGINT AUTO_INCREMENT PRIMARY KEY, "
            + "order_id VARCHAR(64) NOT NULL, "
            + "items_summary TEXT NOT NULL, "
            + "created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP)");
  }

  private String serializeItems(Object items) {
    try {
      return objectMapper.writeValueAsString(items);
    } catch (JsonProcessingException ex) {
      return String.valueOf(items);
    }
  }

  private String checkDatabase() {
    if (jdbcTemplate == null) {
      return "unconfigured";
    }
    try {
      Integer one = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
      return (one != null && one == 1) ? "connected" : "unknown";
    } catch (Exception ex) {
      return "unavailable";
    }
  }
}

@RestController
class HealthController {
  @GetMapping("/health")
  public Map<String, String> health() {
    return Map.of("status", "ok");
  }
}
