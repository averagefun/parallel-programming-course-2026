package lab3;

import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.RecursiveTask;

import static lab3.SearchResult.NO_FLIGHT;

final class RouteSearch {
    private static final int DAY_MINUTES = 1440;
    private static final int MIN_PERESADKA = 60;
    private static final int MAX_PERESADKA = 360;

    private final Schedule schedule;
    private final FlightIndex index;

    RouteSearch(Schedule schedule) {
        this.schedule = schedule;
        index = new FlightIndex(schedule);
    }

    SearchResult search(int from, int to, int day, int threads, ForkJoinPool pool, int threshold)
            throws InterruptedException {
        if (from == to) {
            return new SearchResult();
        }

        int[] flights = index.from(from);
        int start = index.lowerBound(flights, (long) day * DAY_MINUTES);
        int end = index.lowerBound(flights, (long) (day + 1) * DAY_MINUTES); // не включаем след день
        if (threads == 0 || start == end) {
            return searchRange(from, to, flights, start, end);
        }
        if (pool != null) {
            return pool.invoke(new SearchTask(from, to, flights, start, end, threshold));
        }
        return searchStatic(from, to, flights, start, end, threads);
    }

    private SearchResult searchStatic(int from, int to, int[] flights, int start, int end, int threads)
            throws InterruptedException {
        Thread[] workers = new Thread[threads];
        SearchResult[] partials = new SearchResult[threads];
        int flightCount = end - start;
        for (int i = 0; i < threads; i++) {
            int part = i;
            int partStart = start + (int) ((long) flightCount * i / threads);
            int partEnd = start + (int) ((long) flightCount * (i + 1) / threads);
            workers[i] = new Thread(() -> partials[part] = searchRange(from, to, flights, partStart, partEnd));
            workers[i].start();
        }
        for (Thread worker : workers) {
            worker.join();
        }

        SearchResult result = new SearchResult();
        for (SearchResult partial : partials) {
            if (partial == null) {
                throw new IllegalStateException("thread did not finish range");
            }
            result.merge(partial);
        }
        return result;
    }

    private SearchResult searchRange(int from, int to, int[] flights, int start, int end) {
        SearchResult result = new SearchResult();
        for (int i = start; i < end; i++) {
            int first = flights[i];
            int next = schedule.to(first);
            if (next == from) {
                continue;
            }

            int departure = schedule.dep(first);
            int arrival = schedule.arr(first);
            int price = schedule.price(first);
            if (next == to) {
                result.add(price, (long) arrival - departure, first, NO_FLIGHT, NO_FLIGHT);
            } else {
                searchConnections(from, to, next, first, departure, arrival, price, result);
            }
        }
        return result;
    }

    private void searchConnections(int from, int to, int connection, int first, int departure,
                                   long arrival, int firstPrice, SearchResult result) {
        int[] flights = index.from(connection);
        int start = index.lowerBound(flights, arrival + MIN_PERESADKA);
        int end = index.lowerBound(flights, arrival + MAX_PERESADKA + 1);
        for (int i = start; i < end; i++) { // MAX_PERESADKA включительно
            int second = flights[i];
            int next = schedule.to(second);
            if (next == from || next == connection) {
                continue;
            }

            long price = (long) firstPrice + schedule.price(second);
            long secondArrival = schedule.arr(second);
            if (next == to) {
                result.add(price, secondArrival - departure, first, second, NO_FLIGHT);
                continue;
            }

            int[] lastFlights = index.fromTo(next, to);
            int lastStart = index.lowerBound(lastFlights, secondArrival + MIN_PERESADKA);
            int lastEnd = index.lowerBound(lastFlights, secondArrival + MAX_PERESADKA + 1);
            for (int j = lastStart; j < lastEnd; j++) {
                int last = lastFlights[j];
                result.add(price + schedule.price(last), (long) schedule.arr(last) - departure,
                        first, second, last);
            }
        }
    }

    private final class SearchTask extends RecursiveTask<SearchResult> {
        private final int from;
        private final int to;
        private final int[] flights;
        private final int start;
        private final int end;
        private final int threshold;

        private SearchTask(int from, int to, int[] flights, int start, int end, int threshold) {
            this.from = from;
            this.to = to;
            this.flights = flights;
            this.start = start;
            this.end = end;
            this.threshold = threshold;
        }

        @Override
        protected SearchResult compute() {
            if (end - start <= threshold) {
                return searchRange(from, to, flights, start, end);
            }

            int mid = start + (end - start) / 2;
            var left = new SearchTask(from, to, flights, start, mid, threshold);
            left.fork();
            SearchResult right = new SearchTask(from, to, flights, mid, end, threshold).compute();
            right.merge(left.join());
            return right;
        }
    }
}
