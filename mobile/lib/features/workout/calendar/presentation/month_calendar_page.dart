import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../log/data/log_models.dart';
import '../../log/presentation/log_detail_page.dart';
import '../../log/presentation/log_format.dart';
import '../../schedule/presentation/schedule_detail_page.dart';
import '../../schedule/presentation/schedule_week_page.dart';
import '../../workout_widgets.dart';
import '../application/calendar_providers.dart';
import '../data/calendar_models.dart';

const _weekdayLabels = ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN'];

String _monthKey(DateTime d) =>
    '${d.year}-${d.month.toString().padLeft(2, '0')}';

/// Lịch tháng + chuỗi ngày tập (docs/43 §5). [todayOverride] chỉ để test cố định "hôm nay".
class MonthCalendarPage extends ConsumerStatefulWidget {
  const MonthCalendarPage({super.key, this.todayOverride});

  final DateTime? todayOverride;

  @override
  ConsumerState<MonthCalendarPage> createState() => _MonthCalendarPageState();
}

class _MonthCalendarPageState extends ConsumerState<MonthCalendarPage> {
  late DateTime _month; // ngày 1 của tháng đang xem

  DateTime get _today => widget.todayOverride ?? today();

  @override
  void initState() {
    super.initState();
    final t = _today;
    _month = DateTime.utc(t.year, t.month, 1);
  }

  void _goMonth(int delta) => setState(
    () => _month = DateTime.utc(_month.year, _month.month + delta, 1),
  );

  void _goToday() {
    final t = _today;
    setState(() => _month = DateTime.utc(t.year, t.month, 1));
  }

  Future<void> _openDay(DateTime day) async {
    final key = _monthKey(_month);
    await showModalBottomSheet<void>(
      context: context,
      isScrollControlled: true,
      showDragHandle: true,
      builder: (_) => _DaySheet(day: day, today: _today),
    );
    if (!mounted) return;
    ref.invalidate(calendarMonthProvider(key));
  }

  @override
  Widget build(BuildContext context) {
    final key = _monthKey(_month);
    final calendar = ref.watch(calendarMonthProvider(key));
    final t = _today;
    final isCurrent = _month.year == t.year && _month.month == t.month;

    return GymScaffold(
      appBar: GymAppBar(
        eyebrow: 'NHẬT KÝ THÁNG',
        title: 'Lịch tháng',
        bottom: PreferredSize(
          preferredSize: const Size.fromHeight(56),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(16, 0, 16, 12),
            child: Container(
              height: 42,
              padding: const EdgeInsets.symmetric(horizontal: 4),
              decoration: BoxDecoration(
                color: Colors.black.withValues(alpha: 0.22),
                borderRadius: BorderRadius.circular(14),
                border: Border.all(color: Colors.white.withValues(alpha: 0.14)),
              ),
              child: Row(
                children: [
                  IconButton(
                    key: const Key('month-prev'),
                    tooltip: 'Tháng trước',
                    visualDensity: VisualDensity.compact,
                    onPressed: () => _goMonth(-1),
                    icon: const Icon(
                      Icons.chevron_left_rounded,
                      color: Colors.white,
                    ),
                  ),
                  Expanded(
                    child: Text(
                      'Tháng ${_month.month}/${_month.year}',
                      key: const Key('month-label'),
                      textAlign: TextAlign.center,
                      overflow: TextOverflow.ellipsis,
                      style: const TextStyle(
                        color: Colors.white,
                        fontWeight: FontWeight.w700,
                        fontSize: 13.5,
                      ),
                    ),
                  ),
                  IconButton(
                    key: const Key('month-next'),
                    tooltip: 'Tháng sau',
                    visualDensity: VisualDensity.compact,
                    onPressed: () => _goMonth(1),
                    icon: const Icon(
                      Icons.chevron_right_rounded,
                      color: Colors.white,
                    ),
                  ),
                  if (!isCurrent)
                    Padding(
                      padding: const EdgeInsets.only(right: 4),
                      child: TextButton(
                        key: const Key('month-today'),
                        style: TextButton.styleFrom(
                          backgroundColor: GymColors.accentLime,
                          foregroundColor: GymColors.heroDark,
                          padding: const EdgeInsets.symmetric(horizontal: 10),
                          minimumSize: const Size(0, 30),
                          shape: RoundedRectangleBorder(
                            borderRadius: BorderRadius.circular(10),
                          ),
                          textStyle: const TextStyle(
                            fontSize: 11.5,
                            fontWeight: FontWeight.w800,
                          ),
                        ),
                        onPressed: _goToday,
                        child: const Text('Về tháng này'),
                      ),
                    ),
                ],
              ),
            ),
          ),
        ),
      ),
      body: calendar.when(
        skipLoadingOnRefresh: !calendar.hasError,
        loading: () => const Center(child: CircularProgressIndicator()),
        error: (e, _) => ErrorRetry(
          error: e,
          onRetry: () => ref.invalidate(calendarMonthProvider(key)),
        ),
        data: (cal) => RefreshIndicator(
          color: GymColors.vibrantGreen,
          onRefresh: () => ref.refresh(calendarMonthProvider(key).future),
          child: SingleChildScrollView(
            physics: const AlwaysScrollableScrollPhysics(),
            padding: const EdgeInsets.fromLTRB(16, 14, 16, 28),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.stretch,
              children: [
                _StreakCard(streak: cal.streak),
                const SizedBox(height: 12),
                GymCard(
                  padding: const EdgeInsets.fromLTRB(10, 12, 10, 12),
                  child: Column(
                    children: [
                      _Grid(month: _month, cal: cal, onTapDay: _openDay),
                      const SizedBox(height: 10),
                      Text(
                        '${cal.summary.workoutDays} ngày tập · ${cal.summary.logCount} buổi',
                        key: const Key('month-summary'),
                        style: const TextStyle(
                          fontWeight: FontWeight.w800,
                          color: GymColors.heroMid,
                        ),
                      ),
                    ],
                  ),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }
}

class _StreakCard extends StatelessWidget {
  const _StreakCard({required this.streak});

  final Streak streak;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final hint = streak.current == 0
        ? 'Bắt đầu chuỗi mới hôm nay'
        : (!streak.activeToday ? 'Tập hôm nay để giữ chuỗi' : null);
    return GymCard(
      cardKey: const Key('streak-card'),
      borderColor: streak.current > 0
          ? GymColors.flameOrange.withValues(alpha: 0.45)
          : null,
      child: Row(
        children: [
          Container(
            width: 44,
            height: 44,
            decoration: BoxDecoration(
              color: GymColors.flameOrange.withValues(alpha: 0.12),
              borderRadius: BorderRadius.circular(14),
            ),
            child: const Icon(
              Icons.local_fire_department_rounded,
              color: GymColors.flameOrange,
            ),
          ),
          const SizedBox(width: 12),
          Expanded(
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(
                  '${streak.current} ngày liên tiếp',
                  style: const TextStyle(
                    fontWeight: FontWeight.w800,
                    fontSize: 17,
                  ),
                ),
                Text(
                  'Dài nhất: ${streak.longest} ngày',
                  style: TextStyle(color: scheme.onSurfaceVariant),
                ),
                if (hint != null)
                  Padding(
                    padding: const EdgeInsets.only(top: 2),
                    child: Text(
                      hint,
                      style: const TextStyle(
                        color: GymColors.flameOrange,
                        fontWeight: FontWeight.w700,
                        fontSize: 13,
                      ),
                    ),
                  ),
              ],
            ),
          ),
        ],
      ),
    );
  }
}

class _Grid extends StatelessWidget {
  const _Grid({required this.month, required this.cal, required this.onTapDay});

  final DateTime month;
  final WorkoutCalendar cal;
  final ValueChanged<DateTime> onTapDay;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final lead = month.weekday - DateTime.monday;
    final daysInMonth = DateTime.utc(month.year, month.month + 1, 0).day;
    final total = ((lead + daysInMonth + 6) ~/ 7) * 7;
    final cells = <Widget>[
      for (var i = 0; i < total; i++)
        Expanded(
          child: i < lead || i >= lead + daysInMonth
              ? SizedBox(
                  key: Key(i < lead ? 'cal-pad-lead-$i' : 'cal-pad-trail-$i'),
                  height: 46,
                )
              : _DayCell(
                  date: addDays(month, i - lead),
                  info: cal.on(addDays(month, i - lead)),
                  isToday: addDays(month, i - lead) == cal.today,
                  onTap: onTapDay,
                ),
        ),
    ];
    return Column(
      children: [
        Row(
          children: [
            for (final l in _weekdayLabels)
              Expanded(
                child: Center(
                  child: Text(
                    l,
                    style: TextStyle(
                      color: scheme.onSurfaceVariant,
                      fontWeight: FontWeight.w700,
                      fontSize: 12,
                    ),
                  ),
                ),
              ),
          ],
        ),
        const SizedBox(height: 6),
        for (var r = 0; r < total ~/ 7; r++)
          Padding(
            padding: const EdgeInsets.only(bottom: 4),
            child: Row(children: cells.sublist(r * 7, r * 7 + 7)),
          ),
      ],
    );
  }
}

class _DayCell extends StatelessWidget {
  const _DayCell({
    required this.date,
    required this.info,
    required this.isToday,
    required this.onTap,
  });

  final DateTime date;
  final CalendarDay? info;
  final bool isToday;
  final ValueChanged<DateTime> onTap;

  @override
  Widget build(BuildContext context) {
    final logs = info?.logCount ?? 0;
    final pending = (info?.scheduledCount ?? 0) > 0;
    final missed = (info?.missedCount ?? 0) > 0;
    final trained = logs > 0;
    final scheme = Theme.of(context).colorScheme;
    return Padding(
      padding: const EdgeInsets.all(2),
      child: InkWell(
        key: Key('cal-${isoDate(date)}'),
        borderRadius: BorderRadius.circular(12),
        onTap: () => onTap(date),
        child: Container(
          constraints: const BoxConstraints(minHeight: 42),
          decoration: BoxDecoration(
            color: trained ? GymColors.vibrantGreen : null,
            borderRadius: BorderRadius.circular(12),
            border: isToday
                ? Border.all(color: GymColors.heroMid, width: 2.2)
                : null,
          ),
          child: Stack(
            alignment: Alignment.center,
            children: [
              Column(
                mainAxisSize: MainAxisSize.min,
                children: [
                  Text(
                    '${date.day}',
                    style: TextStyle(
                      fontWeight: trained || isToday
                          ? FontWeight.w800
                          : FontWeight.w600,
                      color: trained ? Colors.white : scheme.onSurface,
                    ),
                  ),
                  if (logs > 1)
                    Text(
                      'x$logs',
                      key: Key('cal-count-${isoDate(date)}'),
                      style: const TextStyle(
                        color: Colors.white,
                        fontSize: 9.5,
                        fontWeight: FontWeight.w800,
                        height: 1,
                      ),
                    ),
                ],
              ),
              if (missed && !pending)
                Positioned(
                  bottom: 3,
                  child: Container(
                    key: Key('cal-missed-${isoDate(date)}'),
                    width: 5,
                    height: 5,
                    decoration: BoxDecoration(
                      color: scheme.error,
                      shape: BoxShape.circle,
                    ),
                  ),
                ),
              if (pending)
                Positioned(
                  bottom: 3,
                  child: Container(
                    key: Key('cal-dot-${isoDate(date)}'),
                    width: 5,
                    height: 5,
                    decoration: BoxDecoration(
                      color: trained ? Colors.white : GymColors.bodyBlue,
                      shape: BoxShape.circle,
                    ),
                  ),
                ),
            ],
          ),
        ),
      ),
    );
  }
}

class _DaySheet extends ConsumerWidget {
  const _DaySheet({required this.day, required this.today});

  final DateTime day;
  final DateTime today;

  Future<void> _push(BuildContext context, WidgetRef ref, Widget page) async {
    await Navigator.of(context)
        .push(MaterialPageRoute<void>(builder: (_) => page));
    ref.invalidate(daySchedulesProvider(day));
    ref.invalidate(dayLogsProvider(day));
    ref.invalidate(calendarMonthProvider);
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final scheme = Theme.of(context).colorScheme;
    final schedules = ref.watch(daySchedulesProvider(day));
    final logs = ref.watch(dayLogsProvider(day));
    final error = schedules.error ?? logs.error;

    Widget body;
    if (error != null) {
      body = ErrorRetry(
        error: error,
        onRetry: () {
          ref.invalidate(daySchedulesProvider(day));
          ref.invalidate(dayLogsProvider(day));
        },
      );
    } else if (!schedules.hasValue || !logs.hasValue) {
      body = const Padding(
        padding: EdgeInsets.all(32),
        child: Center(child: CircularProgressIndicator()),
      );
    } else {
      final items = schedules.requireValue.items;
      final logItems = logs.requireValue.items;
      body = Column(
        crossAxisAlignment: CrossAxisAlignment.stretch,
        children: [
          if (items.isEmpty && logItems.isEmpty)
            Padding(
              padding: const EdgeInsets.symmetric(vertical: 20),
              child: Text(
                'Ngày này chưa có lịch hay buổi tập nào.',
                key: const Key('day-sheet-empty'),
                textAlign: TextAlign.center,
                style: TextStyle(color: scheme.onSurfaceVariant),
              ),
            ),
          if (items.isNotEmpty) ...[
            const _SheetHeading('Lịch tập'),
            for (final s in items)
              Padding(
                padding: const EdgeInsets.only(bottom: 8),
                child: ScheduleTile(
                  item: s,
                  today: today,
                  onTap: () =>
                      _push(context, ref, ScheduleDetailPage(id: s.id)),
                ),
              ),
          ],
          if (logItems.isNotEmpty) ...[
            const _SheetHeading('Đã ghi'),
            for (final l in logItems)
              _SheetLogTile(
                log: l,
                onTap: () => _push(context, ref, LogDetailPage(id: l.id)),
              ),
          ],
        ],
      );
    }

    return SafeArea(
      child: SingleChildScrollView(
        key: const Key('day-sheet'),
        padding: const EdgeInsets.fromLTRB(16, 0, 16, 20),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            Text(
              '${viWeekday(day)}, ${viDate(day)}',
              style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 17),
            ),
            const SizedBox(height: 10),
            body,
          ],
        ),
      ),
    );
  }
}

class _SheetHeading extends StatelessWidget {
  const _SheetHeading(this.text);

  final String text;

  @override
  Widget build(BuildContext context) => Padding(
    padding: const EdgeInsets.only(top: 4, bottom: 8),
    child: Text(
      text,
      style: TextStyle(
        fontWeight: FontWeight.w800,
        color: Theme.of(context).colorScheme.onSurfaceVariant,
      ),
    ),
  );
}

class _SheetLogTile extends StatelessWidget {
  const _SheetLogTile({required this.log, required this.onTap});

  final LogSummary log;
  final VoidCallback onTap;

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Padding(
      padding: const EdgeInsets.only(bottom: 8),
      child: Material(
        color: scheme.surfaceContainerLowest,
        borderRadius: BorderRadius.circular(12),
        child: ListTile(
          key: Key('day-log-${log.id}'),
          dense: true,
          shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(12),
            side: BorderSide(
              color: scheme.outlineVariant.withValues(alpha: 0.55),
            ),
          ),
          leading: const Icon(
            Icons.check_circle_rounded,
            color: GymColors.vibrantGreen,
          ),
          title: Text(
            log.title,
            style: const TextStyle(fontWeight: FontWeight.w700, fontSize: 14.5),
          ),
          subtitle: Text(
            totalsText(log),
            maxLines: 1,
            overflow: TextOverflow.ellipsis,
          ),
          trailing: const Icon(Icons.chevron_right_rounded),
          onTap: onTap,
        ),
      ),
    );
  }
}
