package lab3;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.ForkJoinPool;

public final class Stage1 {
    private final Schedule schedule;
    private final RouteSearch routeSearch;

    private Stage1(Schedule schedule) {
        this.schedule = schedule;
        routeSearch = new RouteSearch(schedule);
    }

    static void main(String[] args) throws IOException, InterruptedException {
        // lab3.Stage1 [seq | static <threads> | fj <threads> <threshold>]

        int threads = 0;
        int threshold = 0;
        if (args.length == 2 && args[0].equals("static")) {
            threads = Integer.parseInt(args[1]);
        } else if (args.length == 3 && args[0].equals("fj")) {
            threads = Integer.parseInt(args[1]);
            threshold = Integer.parseInt(args[2]);
        }

        Path data = Path.of("../data");
        try (ForkJoinPool pool = threshold == 0 ? null : new ForkJoinPool(threads)) {
            var stage = new Stage1(Schedule.open(data.resolve("schedule.bin")));
            stage.runQueries(data.resolve("queries.txt"), threads, pool, threshold);
        }
    }

    private void runQueries(Path queries, int threads, ForkJoinPool pool, int threshold)
            throws IOException, InterruptedException {
        int queryNo = 0;
        for (String line : Files.readAllLines(queries)) {
            String[] fields = line.split(" ");
            int from = schedule.airportId(fields[0]);
            int to = schedule.airportId(fields[1]);
            int day = Integer.parseInt(fields[2]);

            long start = System.nanoTime();
            SearchResult result = routeSearch.search(from, to, day, threads, pool, threshold);
            List<SearchResult.Route> best = result.sortedRoutes();
            double ms = (System.nanoTime() - start) / 1_000_000.0;

            System.out.printf("Q%d %s %s %d count=%d ms=%.3f%n",
                    ++queryNo, fields[0], fields[1], day, result.count(), ms);
            for (var route : best) {
                System.out.printf("  %d %d %s%n", route.price(), route.duration(), route.flightIds());
            }
        }
    }
}
