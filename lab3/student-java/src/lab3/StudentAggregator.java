package lab3;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import lab3.Answer.RouteResult;

public class StudentAggregator implements Aggregator {
    private final AirlineClient client;
    private final long reserveNanos;
    private final ExecutorService dispatcher = Executors.newSingleThreadExecutor();
    private final ExecutorService workers;

    public StudentAggregator(Kit kit) {
        client = kit.client();
        reserveNanos = TimeUnit.MILLISECONDS.toNanos(kit.intOption("reserveMs", 15));
        String mode = kit.options().getOrDefault("mode", "blocking");
        workers = switch (mode) {
            case "blocking" -> Executors.newFixedThreadPool(kit.intOption("pool", 200));
            case "virtual" -> Executors.newVirtualThreadPerTaskExecutor();
            default -> throw new IllegalArgumentException("wrong mode");
        };
    }

    @Override
    public CompletableFuture<Answer> search(Search search) {
        return CompletableFuture.completedFuture(search)
                .thenComposeAsync(this::startSearch, dispatcher);
    }

    private CompletableFuture<Answer> startSearch(Search search) {
        Map<PriceKey, CompletableFuture<PriceResult>> prices = new HashMap<>();
        for (Search.Route route : search.routes()) {
            for (Flight flight : route.flights()) {
                prices.computeIfAbsent(flight.priceKey(), key ->
                        CompletableFuture.supplyAsync(() -> requestPrice(search, key), workers));
            }
        }
        return CompletableFuture.allOf(prices.values().toArray(CompletableFuture<?>[]::new))
                .thenApply(ignored -> buildAnswer(search, prices));
    }

    private PriceResult requestPrice(Search search, PriceKey key) {
        long remaining = search.remainingNanos() - reserveNanos;
        if (remaining <= 0) {
            return PriceResult.TIMEOUT;
        }

        try {
            return client.get(key, search.id(), Duration.ofNanos(remaining));
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return PriceResult.TIMEOUT;
        }
    }

    private static Answer buildAnswer(Search search, Map<PriceKey, CompletableFuture<PriceResult>> prices) {
        List<RouteResult> results = new ArrayList<>(search.routes().size());
        for (Search.Route route : search.routes()) {
            results.add(priceRoute(route, prices));
        }
        return Answer.of(search, results);
    }

    private static RouteResult priceRoute(Search.Route route, Map<PriceKey, CompletableFuture<PriceResult>> prices) {
        int sum = 0;
        boolean allPriced = true;
        for (Flight flight : route.flights()) {
            PriceResult result = prices.get(flight.priceKey()).join();
            if (!result.ok()) {
                allPriced = false;
                continue;
            }
            int price = result.priceOf(flight.id());
            if (price < 0) {
                return RouteResult.NO_SEATS;
            }
            sum += price;
        }
        return allPriced ? RouteResult.priced(sum) : RouteResult.UNPRICED;
    }

    @Override
    public void close() {
        dispatcher.close();
        workers.close();
    }
}
