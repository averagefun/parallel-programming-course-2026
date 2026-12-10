import json
import sys
from pathlib import Path

import matplotlib

matplotlib.use('Agg')
import matplotlib.pyplot as plt


def main():
    series = json.loads(Path(sys.argv[1]).read_text())['series']
    plots = Path(__file__).parent / 'plots'
    plots.mkdir(exist_ok=True)
    styles = {
        'pool200': ('Пул 200', '#2064aa', 'o'),
        'pool400': ('Пул 400', '#bb4d00', 's'),
        'virtual': ('Виртуальные потоки', '#16765d', '^'),
    }
    rates = sorted({row['rate'] for rows in series.values() for row in rows})

    for metric, ylabel, threshold, filename in (
        ('p99ms', 'p99, мс', 300, 'stage2-p99.png'),
        ('answered%', 'answered, %', 98, 'stage2-answered.png'),
    ):
        fig, ax = plt.subplots(figsize=(7, 4), layout='constrained')
        for mode, (name, color, marker) in styles.items():
            rows = series[mode]
            small_pool = mode == 'pool200'
            ax.plot([row['rate'] for row in rows], [row[metric] for row in rows],
                    marker=marker, color=color, label=name,
                    linestyle='--' if small_pool else '-',
                    markersize=4 if small_pool else 6, zorder=2.5 if small_pool else 2)
            failed = next(row for row in rows if row['status'] == 'fails')
            ax.scatter(failed['rate'], failed[metric], s=110, facecolors='none',
                       edgecolors=color, linewidths=1.5, zorder=3)

        ax.axhline(threshold, color='#687683', linestyle='--', label=f'Порог {threshold}')
        ax.scatter([], [], s=90, facecolors='none', edgecolors='#687683', label='Первый fails')
        ax.set(xlabel='Поисков/с', ylabel=ylabel)
        ax.set_xticks(rates)
        ax.grid(axis='y', alpha=.25)
        ax.legend(loc='upper left' if metric == 'p99ms' else 'lower right')
        fig.savefig(plots / filename, dpi=160)
        plt.close(fig)


if __name__ == '__main__':
    main()
