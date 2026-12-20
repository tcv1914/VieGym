import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../../core/network/api_client.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../program/application/program_providers.dart';
import '../../program/data/program_models.dart';
import '../../workout_widgets.dart';
import '../application/schedule_plan.dart';
import '../data/schedule_api.dart';

/// MH14: gán lịch theo thứ trong tuần (vd. T2/T4/T6) cho N tuần. Các buổi của giáo án
/// được xếp xoay vòng theo thứ tự. Một yêu cầu `POST /workout-schedules/generate`: server tạo
/// tất cả hoặc không tạo gì. Pop trả `true` nếu có tạo lịch.
class ScheduleAssignPage extends ConsumerStatefulWidget {
  const ScheduleAssignPage({super.key});

  @override
  ConsumerState<ScheduleAssignPage> createState() => _ScheduleAssignPageState();
}

class _ScheduleAssignPageState extends ConsumerState<ScheduleAssignPage> {
  static const _labels = ['T2', 'T3', 'T4', 'T5', 'T6', 'T7', 'CN'];

  String? _programId;
  final Set<int> _weekdays = {DateTime.monday, DateTime.wednesday, DateTime.friday};
  int _weeks = 4;
  late DateTime _start = today();
  TimeOfDay? _time;
  bool _saving = false;

  Future<void> _pickTime() async {
    final picked = await showTimePicker(
      context: context,
      initialTime: _time ?? const TimeOfDay(hour: 18, minute: 0),
    );
    if (picked != null) setState(() => _time = picked);
  }

  Future<void> _pickStart() async {
    final now = today();
    final picked = await showDatePicker(
      context: context,
      initialDate: _start,
      firstDate: now,
      lastDate: addDays(now, 365),
    );
    if (picked != null) setState(() => _start = dateOnly(picked));
  }

  Future<void> _save(ProgramDetail program) async {
    final slots = planSlots(
      start: _start,
      weekdays: _weekdays,
      weeks: _weeks,
      dayCount: program.days.length,
    );
    if (slots.isEmpty) {
      showSnack(context, 'Hãy chọn ít nhất một thứ trong tuần');
      return;
    }
    if (program.days.any((d) => d.hasInactiveExercise)) {
      showSnack(context, 'Giáo án còn bài đã ngừng sử dụng. Hãy thay bài trước khi xếp lịch.');
      return;
    }
    setState(() => _saving = true);
    final api = ref.read(scheduleApiProvider);
    final timeText = _time == null ? null : hhmm(_time!.hour, _time!.minute);
    try {
      final created = await api.generate(
        workoutProgramId: program.id,
        startDate: _start,
        weeks: _weeks,
        weekdays: _weekdays.toList()..sort(),
        startTime: timeText,
      );
      if (!mounted) return;
      showSnack(context, 'Đã xếp $created buổi tập');
      Navigator.of(context).pop(true);
    } catch (e) {
      if (!mounted) return;
      setState(() => _saving = false);
      showSnack(context, e is ApiException ? e.message : createErrorText(e));
    }
  }

  @override
  Widget build(BuildContext context) {
    final programs = ref.watch(myProgramsProvider);
    return GymScaffold(
      appBar: const GymAppBar(eyebrow: 'XẾP LỊCH', title: 'Xếp lịch theo thứ'),
      body: programs.when(
        loading: () => const Center(child: CircularProgressIndicator()),
        error: (e, _) => ErrorRetry(
          error: e,
          onRetry: () => ref.invalidate(myProgramsProvider),
        ),
        data: (items) {
          if (items.isEmpty) {
            return const StatusMessage(
              icon: Icons.event_note_rounded,
              text: 'Bạn chưa có giáo án. Tạo hoặc chọn một giáo án mẫu trước.',
            );
          }
          final id =
              _programId ??
              (items.where((p) => p.isActive).firstOrNull ?? items.first).id;
          final detail = ref.watch(programDetailProvider(id));
          return ListView(
            padding: const EdgeInsets.fromLTRB(16, 16, 16, 32),
            children: [
              DropdownButtonFormField<String>(
                key: const Key('assign-program'),
                initialValue: id,
                isExpanded: true,
                decoration: gymInputDecoration(context, labelText: 'Giáo án'),
                items: [
                  for (final p in items)
                    DropdownMenuItem(
                      value: p.id,
                      child: Text(
                        p.name,
                        maxLines: 1,
                        overflow: TextOverflow.ellipsis,
                      ),
                    ),
                ],
                onChanged: (v) => setState(() => _programId = v),
              ),
              const SizedBox(height: 16),
              const Text('Các thứ tập trong tuần',
                  style: TextStyle(fontWeight: FontWeight.w700)),
              const SizedBox(height: 8),
              Wrap(
                spacing: 8,
                children: [
                  for (var i = 0; i < 7; i++)
                    FilterChip(
                      key: Key('assign-wd-${i + 1}'),
                      label: Text(_labels[i]),
                      selected: _weekdays.contains(i + 1),
                      onSelected: (v) => setState(
                        () => v ? _weekdays.add(i + 1) : _weekdays.remove(i + 1),
                      ),
                    ),
                ],
              ),
              const SizedBox(height: 16),
              Row(
                children: [
                  const Expanded(
                    child: Text('Số tuần',
                        style: TextStyle(fontWeight: FontWeight.w700)),
                  ),
                  IconButton(
                    key: const Key('assign-weeks-minus'),
                    onPressed: _weeks <= 1 ? null : () => setState(() => _weeks--),
                    icon: const Icon(Icons.remove_circle_outline_rounded),
                  ),
                  Text('$_weeks', key: const Key('assign-weeks')),
                  IconButton(
                    key: const Key('assign-weeks-plus'),
                    onPressed: _weeks >= 12 ? null : () => setState(() => _weeks++),
                    icon: const Icon(Icons.add_circle_outline_rounded),
                  ),
                ],
              ),
              ListTile(
                contentPadding: EdgeInsets.zero,
                title: const Text('Bắt đầu từ'),
                subtitle: Text('${viWeekday(_start)}, ${viDate(_start)}'),
                trailing: const Icon(Icons.calendar_today_rounded),
                onTap: _pickStart,
              ),
              ListTile(
                contentPadding: EdgeInsets.zero,
                title: const Text('Giờ tập (không bắt buộc)'),
                subtitle: Text(
                  _time == null ? 'Chưa đặt' : hhmm(_time!.hour, _time!.minute),
                ),
                trailing: _time == null
                    ? const Icon(Icons.schedule_rounded)
                    : TextButton(
                        key: const Key('assign-clear-time'),
                        onPressed: () => setState(() => _time = null),
                        child: const Text('Bỏ giờ'),
                      ),
                onTap: _pickTime,
              ),
              const SizedBox(height: 8),
              detail.when(
                loading: () => const Center(child: CircularProgressIndicator()),
                error: (e, _) => ErrorRetry(
                  error: e,
                  onRetry: () => ref.invalidate(programDetailProvider(id)),
                ),
                data: (p) {
                  final count = planSlots(
                    start: _start,
                    weekdays: _weekdays,
                    weeks: _weeks,
                    dayCount: p.days.length,
                  ).length;
                  return Column(
                    children: [
                      Text(
                        'Sẽ tạo $count buổi, xoay vòng ${p.days.length} buổi của giáo án.',
                        key: const Key('assign-preview'),
                      ),
                      const SizedBox(height: 12),
                      BusyButton(
                        key: const Key('assign-save'),
                        busy: _saving,
                        onPressed: () => _save(p),
                        icon: Icons.event_available_rounded,
                        label: 'Xếp lịch',
                      ),
                    ],
                  );
                },
              ),
            ],
          );
        },
      ),
    );
  }
}
