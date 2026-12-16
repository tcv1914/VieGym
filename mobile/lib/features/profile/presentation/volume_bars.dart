import 'package:flutter/material.dart';

import '../../../core/format/date_format.dart';
import '../../../core/theme/app_colors.dart';
import '../data/progress_models.dart';

/// 7 cột khối lượng tập (kg × reps) theo ngày; cột hôm nay (`isToday`) tô xanh đậm, các cột
/// còn lại màu trung tính (một màu nhấn duy nhất).
class VolumeBars extends StatelessWidget {
  const VolumeBars({super.key, required this.days});

  final List<DayVolume> days;

  static const _plot = 110.0;

  @override
  Widget build(BuildContext context) {
    final maxVolume = days.fold<double>(0, (m, d) => d.volumeKg > m ? d.volumeKg : m);
    return Semantics(
      label: 'Biểu đồ khối lượng tập 7 ngày gần nhất',
      child: SizedBox(
        height: _plot + 20 + MediaQuery.textScalerOf(context).scale(14),
        child: Row(
          crossAxisAlignment: CrossAxisAlignment.end,
          children: [
            for (final d in days)
              Expanded(
                child: Column(
                  mainAxisAlignment: MainAxisAlignment.end,
                  children: [
                    DecoratedBox(
                      key: Key('volume-bar-${isoDate(d.date)}'),
                      decoration: BoxDecoration(
                        color: d.isToday
                            ? AppColors.primary
                            : AppColors.borderStrong,
                        borderRadius: const BorderRadius.vertical(
                          top: Radius.circular(6),
                        ),
                      ),
                      child: SizedBox(
                        width: 22,
                        height: maxVolume <= 0
                            ? 3
                            : (d.volumeKg / maxVolume * _plot).clamp(3, _plot),
                      ),
                    ),
                    const SizedBox(height: 6),
                    FittedBox(
                      fit: BoxFit.scaleDown,
                      child: Text(
                        d.isToday ? 'Nay' : viDayMonth(d.date),
                        maxLines: 1,
                        style: TextStyle(
                          fontSize: 11,
                          fontWeight: d.isToday ? FontWeight.w800 : FontWeight.w500,
                          color: d.isToday
                              ? AppColors.primaryPressed
                              : AppColors.textTertiary,
                        ),
                      ),
                    ),
                  ],
                ),
              ),
          ],
        ),
      ),
    );
  }
}
