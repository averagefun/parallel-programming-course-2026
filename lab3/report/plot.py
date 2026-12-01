from collections import defaultdict
from pathlib import Path
from statistics import median
import json
import sys

import matplotlib

matplotlib.use('Agg')
import matplotlib.pyplot as plt
from matplotlib.ticker import StrMethodFormatter


def timings(lines, labels, warmups):
    samples = defaultdict(list)
    for line in lines:
        _, origin, destination, day, _, time = line.split()
        label = labels[f'{origin} {destination} {day}']
        samples[label].append(float(time.removeprefix('ms=').replace(',', '.')))
    return {label: median(values[warmups:]) for label, values in samples.items()}


def worker_load(lines, warmups, cpus):
    samples = []
    current = {}
    for line in lines:
        if line.startswith('W '):
            _, worker, routes = line.split()
            current[int(worker)] = int(routes)
        else:
            samples.append(current)
            current = {}
    samples = samples[warmups:]
    workers = sorted({worker for sample in samples for worker in sample})
    loads = [median(sample.get(worker, 0) for sample in samples) / 1_000_000 for worker in workers]
    return loads + [0] * (cpus - len(loads))


def save(fig, directory, name):
    fig.savefig(directory / name, dpi=160)
    plt.close(fig)


def main():
    data = json.loads(Path(sys.argv[1]).read_text())
    plots = Path(__file__).parent / 'plots'
    plots.mkdir(exist_ok=True)
    cpus = data['cpus']
    warmups = data['warmups']
    labels = {query: label for label, query in data['queries'].items()}
    seq = timings(data['seq'], labels, warmups)
    chosen = data['selected_threshold']
    names = {
        'static': 'Статическое деление',
        'fj': f'Fork/Join, порог {chosen}',
        'fj_1': 'Fork/Join, порог 1',
    }
    colors = {'static': '#2064aa', 'fj': '#bb4d00', 'fj_1': '#16765d'}
    modes = {
        mode: {int(threads): timings(lines, labels, warmups) for threads, lines in data[mode].items()}
        for mode in names if mode in data
    }
    threads = sorted(modes['static'])

    for label, query in data['queries'].items():
        fig, ax = plt.subplots(figsize=(7, 4), layout='constrained')
        ax.plot(threads, threads, '--', color='#687683', label='Идеал y = x')
        for mode, results in modes.items():
            speedup = [seq[label] / results[count][label] for count in threads]
            style = 's-' if mode == 'fj_1' else 'o-'
            ax.plot(threads, speedup, style, color=colors[mode], label=names[mode])
        ax.set(title=f'{label} · {query}', xlabel='Потоки', ylabel='Ускорение, раз')
        ax.set_xscale('log', base=2)
        ax.set_yscale('log', base=2)
        ax.set_xticks(threads, threads)
        ax.yaxis.set_major_formatter(StrMethodFormatter('{x:g}'))
        ax.grid(axis='y', alpha=.25)
        ax.legend()
        save(fig, plots, f'speedup-{label.lower()}.png')

    threshold_times = {
        int(threshold): timings(lines, labels, warmups)['Q6']
        for threshold, lines in data['thresholds'].items()
    }
    thresholds = sorted(threshold_times)
    fig, ax = plt.subplots(figsize=(7, 4), layout='constrained')
    ax.plot(thresholds, [threshold_times[threshold] for threshold in thresholds], 'o-', color=colors['fj'])
    ax.scatter(chosen, threshold_times[chosen], s=85, facecolors='white', edgecolors=colors['fj'], zorder=3)
    ax.set(title=f'Q6 · Fork/Join при {cpus} потоках', xlabel='Порог, первых рейсов', ylabel='Время, мс')
    ax.set_xscale('log', base=2)
    ax.set_xticks(thresholds, thresholds)
    ax.grid(axis='y', alpha=.25)
    save(fig, plots, 'threshold-q6.png')

    panels = [mode for mode in modes if mode in data['workers']]
    fig, axes = plt.subplots(1, len(panels), sharey=True, figsize=(4.5 * len(panels), 4), layout='constrained')
    for ax, mode in zip(axes, panels):
        loads = worker_load(data['workers'][mode], warmups, cpus)
        positions = range(1, len(loads) + 1)
        ax.bar(positions, loads, color=colors[mode])
        ax.set(title=names[mode], xlabel='Поток')
        ax.set_xticks(list(positions))
        ax.grid(axis='y', alpha=.25)
        ax.set_axisbelow(True)
    axes[0].set_ylabel('Найдено маршрутов, млн')
    fig.suptitle(f'Q6 · нагрузка на потоки при P = {cpus}')
    save(fig, plots, 'workers-q6.png')


if __name__ == '__main__':
    main()
