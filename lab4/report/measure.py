import json
import subprocess
from pathlib import Path
from time import perf_counter


def main():
    directory = Path(__file__).parent
    command = [str(directory / '../student-java/run.sh'), '--seed', '404', '--map-workers', '4']
    check = subprocess.check_output(command + ['--partitions', '4'], text=True)
    print(check, end='')

    times = {p: {1: [], 2: []} for p in (1, 2, 4, 8, 16)}
    for _ in range(3):
        for partitions, levels in times.items():
            for level, samples in levels.items():
                args = command + ['--level', str(level), '--partitions', str(partitions)]
                start = perf_counter()
                output = subprocess.check_output(args, text=True)
                ms = (perf_counter() - start) * 1000
                samples.append(round(ms, 3))
                print(f'P={partitions} level={level} {ms:.1f} ms', flush=True)
                if 'PASS' not in output:
                    raise RuntimeError(output)

    data = {'check': check.splitlines(), 'times_ms': times}
    (directory / 'measurements.json').write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n')


if __name__ == '__main__':
    main()
