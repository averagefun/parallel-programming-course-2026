import java.util.HashMap;
import java.util.Map;

final class StudentWorker {
    static int partition(String category, int partitions) {
        return Math.floorMod(category.hashCode(), partitions);
    }

    static void map(Broker.Chunk chunk, int partitions, int level, Broker broker) throws Exception {
        Map<String, Long> sums = new HashMap<>();
        for (String row : chunk.rows()) {
            String[] fields = row.split(",", -1);
            if (!fields[3].equals("PAID")) {
                continue;
            }
            String category = fields[1];
            long amount = Long.parseLong(fields[2]);
            if (level == 1) {
                broker.append(partition(category, partitions), fields[0], category, amount);
            } else {
                sums.merge(category, amount, Long::sum);
            }
        }

        for (var entry : sums.entrySet()) {
            String category = entry.getKey();
            String key = chunk.id() + ":" + category;
            broker.append(partition(category, partitions), key, category, entry.getValue());
        }
        broker.ack(chunk.tag());
    }

    static void reduce(int partition, int level, Broker broker) throws Exception {
        Map<String, Long> totals = new HashMap<>();
        int offset = broker.offset(partition);
        while (true) {
            Broker.Batch batch = broker.read(partition, offset, 64);
            if (batch.state() == Broker.State.EOF) {
                break;
            }
            if (batch.state() == Broker.State.WAIT) {
                Thread.sleep(5);
                continue;
            }

            for (Broker.Record record : batch.records()) {
                totals.merge(record.category(), record.value(), Long::sum);
                offset = record.offset() + 1;
            }
            broker.commit(partition, offset);
        }

        for (var entry : totals.entrySet()) {
            if (entry.getValue() != 0) {
                broker.result(partition, entry.getKey(), entry.getValue());
            }
        }
    }
}
