import java.util.HashMap;
import java.util.Map;

final class StudentWorker {
    static int partition(String category, int partitions) {
        return Math.floorMod(category.hashCode(), partitions);
    }

    static void map(Broker.Chunk chunk, int partitions, int level, Broker broker) throws Exception {
        for (String row : chunk.rows()) {
            String[] fields = row.split(",", -1);
            if (!fields[3].equals("PAID")) {
                continue;
            }
            String category = fields[1];
            long amount = Long.parseLong(fields[2]);
            broker.append(partition(category, partitions), fields[0], category, amount);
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
