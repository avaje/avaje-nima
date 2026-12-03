package io.avaje.nima;

import io.avaje.http.client.HttpClient;
import io.avaje.inject.BeanScope;
import io.avaje.inject.spi.AvajeModule;
import io.avaje.inject.spi.Builder;
import io.helidon.http.Status;
import io.helidon.webserver.WebServer;
import io.helidon.webserver.http.Filter;
import io.helidon.webserver.http.FilterChain;
import io.helidon.webserver.http.HttpRouting;
import io.helidon.webserver.http.RoutingRequest;
import io.helidon.webserver.http.RoutingResponse;
import org.junit.jupiter.api.Test;

import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse.BodyHandlers;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class NimaTest {

//  static final class Slow implements Runnable {
//    @Override
//    public void run() {
//      try {
//        for (int i = 0; i < 10; i++) {
//          System.out.print(" stopping " + i);
//          Thread.sleep(1000);
//        }
//        System.out.println("slow stopped now");
//      } catch (InterruptedException e) {
//        e.printStackTrace();
//      }
//    }
//  }

  @Test
  void initTest() {

    BeanScope scope = BeanScope.builder()
      .modules(new EmptyModule())
      .bean(HttpRouting.Builder.class, routes())
      .build();

    WebServer webServer = Nima.builder()
      .configure(scope)
      .port(8085)
      .maxConcurrentRequests(100)
      .maxPayloadSize(4_000)
      .maxTcpConnections(200)
      .shutdownGraceMillis(5_000)
      .shutdownDelay(200)
      .build()
      .start();

    var httpClient = HttpClient.builder().baseUrl("http://localhost:8085")
      .build();

    var res = httpClient.request()
      .path("hi")
      .GET()
      .asString();

    assertThat(res.statusCode()).isEqualTo(200);

    //webServer.stop();
    //webServer.stop();
  }

  @Test
  void filtersAreRegisteredByPriority() throws Exception {
    var order = new ArrayList<String>();
    var scope = BeanScope.builder()
      .modules(new FilterOrderModule(order))
      .bean(HttpRouting.Builder.class, HttpRouting.builder()
        .get("/filter-order", (req, res) -> res.send(String.join(",", order))))
      .build();

    var server = Nima.builder()
      .configure(scope)
      .port(0)
      .build()
      .start();
    try {
      var response = java.net.http.HttpClient.newHttpClient().send(
        HttpRequest.newBuilder(URI.create("http://localhost:" + server.port() + "/filter-order"))
          .GET()
          .build(),
        BodyHandlers.ofString());

      assertThat(response.statusCode()).isEqualTo(200);
      assertThat(response.body()).isEqualTo("first,second");
    } finally {
      server.stop();
    }
  }

  static HttpRouting.Builder routes() {
    return HttpRouting.builder()

      .any("/*", (req, res) -> {
        System.out.println("before any /*");
        res.next();
      })
      .get("/redir", (req, res) -> {
        System.out.println("redir");
        res.status(Status.MOVED_PERMANENTLY_301);
        res.headers().location(URI.create("/hi"));
        res.send();
        //res.send("hi");
        //res.next();
      })
      .get("/hi", (req, res) -> {
        System.out.println("hi");
        res.send("hi");
        //res.next();
      })
      .get("/foo/{+blah}", (req, res) -> {
        System.out.println("foo");
        String blah = req.path().pathParameters().first("blah").orElseThrow();
        res.send("foo blah=" + blah);
      })
      .get("/bar/{blah}", (req, res) -> {
        System.out.println("bar");
        String blah = req.path().pathParameters().first("blah").orElseThrow();
        res.send("bar blah=" + blah);
      })
      .any("/*", (req, res) -> {
        System.out.println("after any /*");
        res.next();
      })
//      .addFilter((chain, req, res) -> {
//        System.out.println("Filter Before path:" + req.path().path() + " raw:" + req.path().rawPath()+" query:" + req.query().rawValue());
//        chain.proceed();
//        System.out.println("Filter After" + req.path());
//      }).addFilter((chain, req, res) -> {
//        System.out.println("Filter222 Before path:" + req.path().path());
//        chain.proceed();
//        System.out.println("Filter222 After" + req.path());
//      })
      ;
  }

  static class EmptyModule implements AvajeModule {

    @Override
    public Class<?>[] classes() {
      return new Class[0];
    }

    @Override
    public void build(Builder builder) {

    }
  }

  static class FilterOrderModule implements AvajeModule {

    private final List<String> order;

    FilterOrderModule(List<String> order) {
      this.order = order;
    }

    @Override
    public Class<?>[] classes() {
      return new Class<?>[0];
    }

    @Override
    public void build(Builder builder) {
      if (builder.isBeanAbsent("second", Filter.class)) {
        builder.asPriority(2).register(new OrderedFilter("second", order));
      }
      if (builder.isBeanAbsent("first", Filter.class)) {
        builder.asPriority(1).register(new OrderedFilter("first", order));
      }
    }
  }

  static class OrderedFilter implements Filter {

    private final String name;
    private final List<String> order;

    OrderedFilter(String name, List<String> order) {
      this.name = name;
      this.order = order;
    }

    @Override
    public void filter(FilterChain chain, RoutingRequest req, RoutingResponse res) {
      order.add(name);
      chain.proceed();
    }
  }
}
