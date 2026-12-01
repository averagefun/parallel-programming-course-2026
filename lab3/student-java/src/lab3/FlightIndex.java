package lab3;

import java.util.Arrays;

final class FlightIndex {
    private static final int[] EMPTY = new int[0];

    private final Schedule schedule;
    private final int[][] byFrom; // вылетаем из from, sort by dep
    private final int[][] byPair; // пара from -> to, sort by dep

    FlightIndex(Schedule schedule) {
        this.schedule = schedule;
        int[] fromSizes = new int[schedule.nAirports];
        int[] pairSizes = new int[schedule.nAirports * schedule.nAirports];
        long[] ordered = new long[schedule.nFlights];

        for (int flight = 0; flight < schedule.nFlights; flight++) {
            int from = schedule.from(flight);
            int to = schedule.to(flight);
            fromSizes[from]++;
            pairSizes[pair(from, to)]++;
                                  //     минуты _ номер
                                  //  0x000005D5_0000002A
            ordered[flight] = ((long) schedule.dep(flight) << 32) | Integer.toUnsignedLong(flight);
        }

        Arrays.sort(ordered);
        byFrom = allocate(fromSizes);
        byPair = allocate(pairSizes);
        Arrays.fill(fromSizes, 0); // теперь юзаем sizes как позицию вставки
        Arrays.fill(pairSizes, 0);

        for (long key : ordered) {
            int flight = (int) key;
            int from = schedule.from(flight);
            int pair = pair(from, schedule.to(flight));
            byFrom[from][fromSizes[from]++] = flight;
            byPair[pair][pairSizes[pair]++] = flight;
        }
    }

    int[] from(int airport) {
        return byFrom[airport];
    }

    int[] fromTo(int from, int to) {
        return byPair[pair(from, to)];
    }

    // dep(flight) >= minute
    int lowerBound(int[] flights, long minute) {
        int low = 0;
        int high = flights.length;
        while (low < high) {
            int mid = low + (high - low) / 2;
            if (schedule.dep(flights[mid]) < minute) {
                low = mid + 1;
            } else {
                high = mid;
            }
        }
        return low;
    }

    private int pair(int from, int to) {
        return from * schedule.nAirports + to;
    }

    private static int[][] allocate(int[] sizes) {
        int[][] buckets = new int[sizes.length][];
        for (int i = 0; i < sizes.length; i++) {
            buckets[i] = sizes[i] == 0 ? EMPTY : new int[sizes[i]];
        }
        return buckets;
    }
}
