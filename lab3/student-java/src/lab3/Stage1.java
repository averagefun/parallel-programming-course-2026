package lab3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

public final class Stage1 {
    private static final int DAY_MINUTES = 1440;
    private static final int MIN_PERESADKA = 60;
    private static final int MAX_PERESADKA = 360;
    private static final int TOP_SIZE = 10;
    private static final int NO_FLIGHT = -1;

    private final Schedule schedule;
    private final FlightIndex index;

    private Stage1(Schedule schedule) {
        this.schedule = schedule;
        index = new FlightIndex(schedule);
    }

    static void main() throws IOException {
        Path data = Path.of("../data");
        var stage = new Stage1(Schedule.open(data.resolve("schedule.bin")));
        int queryNo = 0;
        for (String line : Files.readAllLines(data.resolve("queries.txt"))) {
            String[] fields = line.split(" ");
            int from = stage.schedule.airportId(fields[0]);
            int to = stage.schedule.airportId(fields[1]);
            int day = Integer.parseInt(fields[2]);

            long start = System.nanoTime();
            Result result = stage.search(from, to, day);
            List<Route> best = result.sortedRoutes();
            double ms = (System.nanoTime() - start) / 1_000_000.0;

            System.out.printf("Q%d %s %s %d count=%d ms=%.3f%n",
                    ++queryNo, fields[0], fields[1], day, result.count, ms);
            for (Route route : best) {
                System.out.printf("  %d %d %s%n", route.price, route.duration, route.flightIds());
            }
        }
    }

    private Result search(int from, int to, int day) {
        Result result = new Result();
        if (from == to) {
            return result;
        }

        int[] flights = index.from(from);
        int start = index.lowerBound(flights, (long) day * DAY_MINUTES);
        int end = index.lowerBound(flights, (long) (day + 1) * DAY_MINUTES);
        for (int i = start; i < end; i++) { // не включаем след день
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
                                   long arrival, int firstPrice, Result result) {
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

    private static final class Result {
        // head рейс хуже всех из топ 10
        private final PriorityQueue<Route> best = new PriorityQueue<>(TOP_SIZE, Comparator.reverseOrder());
        private long count;

        void add(long price, long duration, int first, int second, int third) {
            count++;
            if (best.size() == TOP_SIZE) {
                Route worst = best.element();
                if (worst.compareTo(price, duration, first, second, third) <= 0) {
                    return;
                }
                best.remove();
            }
            best.add(new Route(price, duration, first, second, third));
        }

        List<Route> sortedRoutes() {
            List<Route> ordered = new ArrayList<>(best);
            ordered.sort(Comparator.naturalOrder());
            return ordered;
        }
    }

    private record Route(long price, long duration, int first, int second, int third)
            implements Comparable<Route> {
        @Override
        public int compareTo(Route other) {
            return compareTo(other.price, other.duration, other.first, other.second, other.third);
        }

        int compareTo(long price, long duration, int first, int second, int third) {
            int order = Long.compare(this.price, price);
            if (order != 0) {
                return order;
            }
            order = Long.compare(this.duration, duration);
            if (order != 0) {
                return order;
            }
            order = Integer.compare(this.first, first);
            if (order != 0) {
                return order;
            }
            order = Integer.compare(this.second, second);
            if (order != 0) {
                return order;
            }
            return Integer.compare(this.third, third);
        }

        String flightIds() {
            if (second == NO_FLIGHT) {
                return Integer.toString(first);
            }
            if (third == NO_FLIGHT) {
                return first + "-" + second;
            }
            return first + "-" + second + "-" + third;
        }
    }
}
