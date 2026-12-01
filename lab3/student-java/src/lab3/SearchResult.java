package lab3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.PriorityQueue;

final class SearchResult {
    static final int NO_FLIGHT = -1;
    private static final int TOP_SIZE = 10;

    // head рейс хуже всех из топ 10
    private final PriorityQueue<Route> best = new PriorityQueue<>(TOP_SIZE, Comparator.reverseOrder());
    private long count;

    void add(long price, long duration, int first, int second, int third) {
        count++;
        if (makeRoomFor(price, duration, first, second, third)) {
            best.add(new Route(price, duration, first, second, third));
        }
    }

    void merge(SearchResult other) {
        count += other.count;
        for (Route route : other.best) {
            if (makeRoomFor(route.price, route.duration, route.first, route.second, route.third)) {
                best.add(route);
            }
        }
    }

    private boolean makeRoomFor(long price, long duration, int first, int second, int third) {
        if (best.size() == TOP_SIZE) {
            Route worst = best.element();
            if (worst.compareTo(price, duration, first, second, third) <= 0) {
                return false;
            }
            best.remove();
        }
        return true;
    }

    long count() {
        return count;
    }

    List<Route> sortedRoutes() {
        List<Route> ordered = new ArrayList<>(best);
        ordered.sort(Comparator.naturalOrder());
        return ordered;
    }

    record Route(long price, long duration, int first, int second, int third)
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
