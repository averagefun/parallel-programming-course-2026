package lab3;

import java.time.Duration;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import lab3.Answer.RouteResult;

public class StudentAggregator implements Aggregator {
    private final Kit kit;
    private final long reserveNanos;
    private final ScheduledThreadPoolExecutor dispatcher = new ScheduledThreadPoolExecutor(1);
    private final ExecutorService workers;
    private final int workerLimit;

    // queue и счетчики апдейтит только диспетчер
    private final ArrayDeque<PriceRequest> pending = new ArrayDeque<>();
    private final Map<String, Integer> activeByAirline = new HashMap<>();
    private int activeWorkers;
    private CompletableFuture<Void> drained;

    private record PriceRequest(Search search, PriceKey key, CompletableFuture<PriceResult> result, boolean retry) {
    }

    public StudentAggregator(Kit kit) {
        this.kit = kit;
        dispatcher.setRemoveOnCancelPolicy(true);
        reserveNanos = TimeUnit.MILLISECONDS.toNanos(kit.intOption("reserveMs", 15));
        String mode = kit.options().getOrDefault("mode", "blocking");
        workerLimit = mode.equals("blocking") ? kit.intOption("pool", 200) : Integer.MAX_VALUE;
        workers = switch (mode) {
            case "blocking" -> Executors.newFixedThreadPool(workerLimit);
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
        if (drained != null) {
            return CompletableFuture.failedFuture(new IllegalStateException("aggregator is closing"));
        }
        Map<PriceKey, CompletableFuture<PriceResult>> prices = new HashMap<>();
        for (Search.Route route : search.routes()) {
            for (Flight flight : route.flights()) {
                prices.computeIfAbsent(flight.priceKey(), key -> {
                    var result = new CompletableFuture<PriceResult>();
                    pending.addLast(new PriceRequest(search, key, result, false));
                    return result;
                });
            }
        }
        var taimer = dispatcher.schedule(() -> expirePending(search), remainingNanos(search), TimeUnit.NANOSECONDS);
        var answer = CompletableFuture.allOf(prices.values().toArray(CompletableFuture<?>[]::new))
                .thenApply(ignored -> buildAnswer(search, prices))
                .whenComplete((result, error) -> taimer.cancel(false));
        dispatchPending();
        return answer;
    }

    private void expirePending(Search search) {
        var queued = pending.iterator();
        while (queued.hasNext()) {
            PriceRequest request = queued.next();
            if (request.search() == search) {
                queued.remove();
                request.result().complete(PriceResult.TIMEOUT);
            }
        }
        completeIfDrained();
    }

    private void dispatchPending() {
        var queued = pending.iterator();
        while (queued.hasNext()) {
            PriceRequest request = queued.next();
            if (remainingNanos(request.search()) <= 0) {
                queued.remove();
                request.result().complete(PriceResult.TIMEOUT);
                continue;
            }
            if (activeWorkers >= workerLimit) {
                break;
            }

            String airline = request.key().airline();
            int active = activeByAirline.getOrDefault(airline, 0);
            if (active >= kit.limit(airline)) {
                continue;
            }
            queued.remove();
            activeByAirline.put(airline, active + 1);
            activeWorkers++;
            CompletableFuture.supplyAsync(() -> requestPrice(request.search(), request.key()), workers)
                    .whenCompleteAsync((price, error) -> finishRequest(request, price, error), dispatcher);
        }

        completeIfDrained();
    }

    private void finishRequest(PriceRequest request, PriceResult price, Throwable error) {
        activeWorkers--;
        activeByAirline.compute(request.key().airline(), (airline, active) -> active == 1 ? null : active - 1);

        if (error != null) {
            request.result().completeExceptionally(error);
        } else if (price.kind() == PriceResult.Kind.ERR && !request.retry() && remainingNanos(request.search()) > 0) {
            pending.addLast(new PriceRequest(request.search(), request.key(), request.result(), true));
        } else {
            request.result().complete(price);
        }
        dispatchPending();
    }

    private long remainingNanos(Search search) {
        return search.remainingNanos() - reserveNanos;
    }

    private PriceResult requestPrice(Search search, PriceKey key) {
        long remaining = remainingNanos(search);
        if (remaining <= 0) {
            return PriceResult.TIMEOUT;
        }

        try {
            return kit.client().get(key, search.id(), Duration.ofNanos(remaining));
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

    private void completeIfDrained() {
        if (drained != null && pending.isEmpty() && activeWorkers == 0) {
            drained.complete(null);
        }
    }

    @Override
    public void close() {
        var done = new CompletableFuture<Void>();
        dispatcher.execute(() -> {
            drained = done;
            dispatchPending();
        });
        done.join();
        dispatcher.close();
        workers.close();
    }
}
