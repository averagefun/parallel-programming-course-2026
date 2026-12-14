import json
import re
import sys
from pathlib import Path
from statistics import mean

import matplotlib

matplotlib.use('Agg')
import matplotlib.pyplot as plt


def main():
    data = json.loads(Path(sys.argv[1]).read_text())
    plots = Path(__file__).parent / 'plots'
    plots.mkdir(exist_ok=True)
    colors = {1: '#2064aa', 2: '#bb4d00', 4: '#16765d'}

    times = data['times_ms']
    partitions = sorted(map(int, times))
    fig, ax = plt.subplots(figsize=(7, 4), layout='constrained')
    for level, style in ((1, 'o-'), (2, 's-')):
        runs = [times[str(p)][str(level)] for p in partitions]
        averages = [mean(row) for row in runs]
        low = [avg - min(row) for avg, row in zip(averages, runs)]
        high = [max(row) - avg for avg, row in zip(averages, runs)]
        ax.errorbar(partitions, averages, yerr=[low, high], fmt=style, capsize=4,
                    color=colors[level], label=f'Уровень {level}')
    ax.set(xlabel='Партиции', ylabel='Время, мс', ylim=(0, None))
    ax.set_xscale('log', base=2)
    ax.set_xticks(partitions, partitions)
    ax.grid(axis='y', alpha=.25)
    ax.legend(loc='center right')
    fig.savefig(plots / 'time.png', dpi=160)
    plt.close(fig)

    counts = [int(value) for value in re.findall(r'shuffle=(\d+)', '\n'.join(data['check']))]
    fig, ax = plt.subplots(figsize=(7, 4), layout='constrained')
    bars = ax.bar([f'Уровень {level}' for level in colors],
                  [counts[level - 1] for level in colors], color=list(colors.values()), width=.6)
    ax.bar_label(bars, padding=4)
    ax.set_ylabel('Записей в shuffle')
    ax.margins(y=.12)
    ax.set_axisbelow(True)
    ax.grid(axis='y', alpha=.25)
    fig.savefig(plots / 'shuffle.png', dpi=160)
    plt.close(fig)


if __name__ == '__main__':
    main()
