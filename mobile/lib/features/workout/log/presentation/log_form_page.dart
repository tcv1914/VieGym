import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../../core/network/api_client.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../../exercise/data/exercise_models.dart';
import '../../../exercise/presentation/exercise_media.dart';
import '../../program/presentation/exercise_picker_page.dart';
import '../../progress/presentation/record_widgets.dart';
import '../../schedule/data/schedule_api.dart';
import '../../schedule/data/schedule_models.dart';
import '../../workout_widgets.dart';
import '../application/log_draft.dart';
import '../application/log_refresh.dart';
import '../data/log_api.dart';
import '../data/log_models.dart';
import 'exercise_run_page.dart';
import 'log_detail_page.dart';

/// Ghi kết quả thực tế (UC06). Ba chế độ cùng một form (docs/42 §5):
/// - theo lịch: màn thực hiện (docs/47 B4) — danh sách dòng có ô tích, bấm dòng mở
///   [ExerciseRunPage]; chỉ bài đã tích được gửi;
/// - [LogFormPage.free]: tập tự do, không gắn lịch;
/// - [LogFormPage.edit]: sửa buổi đã ghi, gửi PUT kèm `revision`; pop `true` khi đã lưu.
class LogFormPage extends ConsumerStatefulWidget {
  const LogFormPage({super.key, required this.schedule, this.clock})
    : editing = null;

  const LogFormPage.free({super.key, this.clock})
    : schedule = null,
      editing = null;

  const LogFormPage.edit({super.key, required LogDetail log, this.clock})
    : schedule = null,
      editing = log;

  final ScheduleDetail? schedule;
  final LogDetail? editing;
  final DateTime Function()? clock;

  @override
  ConsumerState<LogFormPage> createState() => _LogFormPageState();
}

class _LogFormPageState extends ConsumerState<LogFormPage> {
  late final LogDraft _draft;
  final _controllers = <int, TextEditingController>{};
  late final TextEditingController _note;
  late final TextEditingController _name;
  Map<String, String> _errors = {};
  bool _busy = false;
  bool _dirty = false;
  String? _banner;
  Timer? _ticker;

  /// Chế độ theo lịch: màn thực hiện dạng danh sách dòng (docs/47 B4).
  bool get _runMode => widget.schedule != null;

  DateTime _now() => (widget.clock ?? DateTime.now)();

  @override
  void initState() {
    super.initState();
    final editing = widget.editing;
    final schedule = widget.schedule;
    _draft = editing != null
        ? LogDraft.fromLog(editing, now: _now())
        : schedule != null
        ? LogDraft.fromSchedule(schedule, now: _now())
        : LogDraft.free(now: _now());
    _note = TextEditingController(text: _draft.note);
    _name = TextEditingController(text: _draft.workoutName);
    // Đồng hồ đã tập chỉ khi lịch hôm nay (có giờ bắt đầu).
    if (_runMode && _draft.startedAt != null) {
      _ticker = Timer.periodic(const Duration(seconds: 1), (_) {
        if (mounted) setState(() {});
      });
    }
  }

  @override
  void dispose() {
    _ticker?.cancel();
    for (final c in _controllers.values) {
      c.dispose();
    }
    _note.dispose();
    _name.dispose();
    super.dispose();
  }

  TextEditingController _controller(int key, String initial) =>
      _controllers.putIfAbsent(key, () => TextEditingController(text: initial));

  void _disposeSet(DraftSet s) {
    _controllers.remove(s.key * 2)?.dispose();
    _controllers.remove(s.key * 2 + 1)?.dispose();
  }

  void _changed() {
    if (!_dirty) setState(() => _dirty = true);
  }

  void _addSet(DraftLogExercise e) {
    if (e.sets.length >= LogLimits.maxSets) return;
    final last = e.sets.isEmpty ? null : e.sets.last;
    setState(() {
      e.sets.add(DraftSet(weight: last?.weight ?? ''));
      _dirty = true;
    });
  }

  void _removeSet(DraftLogExercise e, DraftSet s) {
    setState(() {
      e.sets.remove(s);
      _disposeSet(s);
      _errors = {};
      _dirty = true;
    });
  }

  void _fillPlanned(DraftLogExercise e) {
    setState(() {
      e.fillPlannedReps();
      for (final s in e.sets) {
        _controllers[s.key * 2]?.text = s.reps;
      }
      _dirty = true;
    });
  }

  String? _err(String path) => _errors[path];

  /// Tích = bài hoàn thành theo các hiệp đã điền sẵn; bài "tự chọn" chưa có tạ → mở chi tiết.
  Future<void> _toggleRun(DraftLogExercise e, bool value) async {
    if (value && !e.setsFilled) {
      await _openRun(e);
      return;
    }
    setState(() {
      e.included = value;
      _errors = {};
      _dirty = true;
    });
  }

  Future<void> _openRun(DraftLogExercise e) async {
    final sets = await Navigator.of(context).push<List<DraftSet>>(
      MaterialPageRoute(builder: (_) => ExerciseRunPage(exercise: e)),
    );
    if (sets == null || !mounted) return;
    setState(() {
      e.replaceSets(sets);
      e.included = true;
      _errors = {};
      _dirty = true;
    });
  }

  Future<void> _pickDate() async {
    final today = dateOnly(_now());
    final picked = await showDatePicker(
      context: context,
      initialDate: _draft.workoutDate ?? today,
      firstDate: addDays(today, -LogLimits.freeBackDays),
      lastDate: today,
      helpText: 'Ngày tập',
    );
    if (picked == null || !mounted) return;
    setState(() {
      _draft.setWorkoutDate(picked);
      _errors = {};
      _dirty = true;
    });
  }

  Future<void> _addExercise() async {
    final picked = await Navigator.of(context).push<ExerciseSummary>(
      MaterialPageRoute(
        builder: (_) => ExercisePickerPage(
          alreadyInDay: {for (final e in _draft.exercises) e.exerciseId},
        ),
      ),
    );
    if (picked == null || !mounted) return;
    setState(() {
      _draft.addExercise(picked.id, picked.name);
      _errors = {};
      _dirty = true;
    });
  }

  Future<void> _submit() async {
    _draft.note = _note.text;
    _draft.workoutName = _name.text;
    final errors = _draft.validate();
    setState(() {
      _errors = errors;
      _banner = null;
    });
    if (errors.isNotEmpty) {
      showSnack(
        context,
        errors['exercises'] ??
            errors['workoutName'] ??
            errors['workoutDate'] ??
            'Kiểm tra lại các ô báo đỏ',
      );
      return;
    }
    final isEdit = _draft.isEdit;
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: Text(isEdit ? 'Lưu thay đổi?' : 'Hoàn thành buổi tập?'),
        content: Text(
          isEdit
              ? 'Thay toàn bộ kết quả cũ bằng ${_draft.included.length} bài, '
                    '${_draft.setCount} hiệp đang nhập. Kỷ lục cá nhân sẽ được tính lại.'
              : 'Lưu ${_draft.included.length} bài, ${_draft.setCount} hiệp. '
                    'Bạn có thể sửa hoặc xóa buổi này sau khi lưu.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Xem lại'),
          ),
          FilledButton(
            key: const Key('log-confirm'),
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Lưu'),
          ),
        ],
      ),
    );
    if (ok != true || !mounted) return;

    setState(() => _busy = true);
    try {
      final api = ref.read(logApiProvider);
      final payload = _draft.toPayload(_now());
      if (isEdit) {
        final log = await api.update(_draft.editingId!, payload);
        await _savedEdit(log);
      } else {
        final log = await api.create(payload);
        await _saved(log.id, records: log.records);
      }
    } on ApiException catch (e) {
      await _handleApiError(e);
    } on NetworkException {
      await _verifyAfterNetworkError();
    } catch (e) {
      if (mounted) setState(() => _banner = e.toString());
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  void _refreshLists() => refreshAfterLogChange(
    ref,
    scheduleId: _draft.scheduleId,
    logId: _draft.editingId,
  );

  Future<void> _saved(
    String logId, {
    List<LogRecord> records = const [],
    String message = 'Đã lưu buổi tập',
  }) async {
    _refreshLists();
    if (!mounted) return;
    _dirty = false;
    showSnack(context, message);
    await showNewRecordsDialog(context, records);
    if (!mounted) return;
    await Navigator.of(context).pushReplacement(
      MaterialPageRoute(builder: (_) => LogDetailPage(id: logId)),
    );
  }

  Future<void> _savedEdit(LogDetail log) async {
    _refreshLists();
    if (!mounted) return;
    _dirty = false;
    showSnack(context, 'Đã lưu thay đổi');
    await showNewRecordsDialog(context, log.records);
    if (mounted) Navigator.of(context).pop(true);
  }

  Future<void> _handleApiError(ApiException e) async {
    if (e.code == 'WORKOUT_ALREADY_LOGGED') {
      _refreshLists();
      final logId = e.details['workoutLogId'] as String?;
      // Tập tự do: cùng clientRequestId = chính lần gửi trước đã lưu → coi là xong, mở log.
      if (_draft.isNewFree && logId != null) {
        await _saved(logId, message: 'Buổi tập đã được lưu trước đó');
        return;
      }
      setState(() {
        _busy = false;
        _banner = 'Buổi này đã được ghi nhận trước đó. Kết quả đã lưu không bị thay đổi.';
      });
      if (logId != null) await _offerExisting(logId);
      return;
    }
    if (e.code == 'VERSION_CONFLICT') {
      await _handleConflict();
      return;
    }
    if (e.code == 'VALIDATION_ERROR' || e.code == 'EXERCISE_INACTIVE') {
      setState(() {
        _errors = e.fieldErrors;
        _banner = e.fieldErrors.isEmpty
            ? e.message
            : 'Kiểm tra lại: ${e.message}';
      });
      return;
    }
    if (e.statusCode == 409 || e.statusCode == 404) _refreshLists();
    setState(() => _banner = e.message);
  }

  /// Log đã bị sửa ở nơi khác: tải lại bản mới, bỏ phần đang nhập.
  Future<void> _handleConflict() async {
    _refreshLists();
    if (!mounted) return;
    await showDialog<void>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Buổi tập đã được sửa ở nơi khác'),
        content: const Text(
          'Dữ liệu mới nhất sẽ được tải lại. Phần bạn đang nhập chưa được lưu.',
        ),
        actions: [
          FilledButton(
            key: const Key('log-conflict-ok'),
            onPressed: () => Navigator.pop(context),
            child: const Text('Tải lại'),
          ),
        ],
      ),
    );
    if (!mounted) return;
    _dirty = false;
    Navigator.of(context).pop(false);
  }

  Future<void> _offerExisting(String logId) async {
    final open = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Đã có kết quả'),
        content: const Text(
          'Buổi này đã được lưu (có thể từ lần gửi trước). Mở kết quả đã lưu? '
          'Dữ liệu đang nhập vẫn giữ ở màn này.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Ở lại'),
          ),
          FilledButton(
            key: const Key('log-open-existing'),
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Mở kết quả'),
          ),
        ],
      ),
    );
    if (open == true && mounted) {
      await Navigator.of(context)
          .push(MaterialPageRoute(builder: (_) => LogDetailPage(id: logId)));
    }
  }

  Future<void> _verifyAfterNetworkError() async {
    final scheduleId = _draft.scheduleId;
    // Tập tự do / sửa không có chỗ tra cứu riêng: gửi lại an toàn nhờ clientRequestId
    // (đã lưu → 409 mở log cũ) hoặc revision (đã lưu → 409 VERSION_CONFLICT).
    if (_draft.isEdit || scheduleId == null) {
      if (mounted) {
        setState(
          () => _banner = _draft.isEdit
              ? 'Chưa xác nhận được thay đổi đã lưu hay chưa (mất kết nối). '
                    'Dữ liệu vẫn còn; khi có mạng hãy bấm "Lưu thay đổi" lại — nếu đã lưu, app sẽ báo và tải lại.'
              : 'Chưa xác nhận được buổi tập đã lưu hay chưa (mất kết nối). '
                    'Dữ liệu vẫn còn; khi có mạng hãy bấm "Hoàn thành" — nếu đã lưu, app sẽ mở kết quả cũ.',
        );
      }
      return;
    }
    try {
      final detail = await ref.read(scheduleApiProvider).detail(scheduleId);
      final logId = detail.item.workoutLogId;
      if (logId != null) {
        await _saved(logId);
        return;
      }
      if (mounted) {
        setState(
          () => _banner = 'Máy chủ chưa nhận được kết quả. Dữ liệu vẫn còn, bấm "Hoàn thành" để gửi lại.',
        );
      }
    } catch (_) {
      if (mounted) {
        setState(
          () => _banner =
              'Chưa xác nhận được buổi tập đã lưu hay chưa (mất kết nối). '
              'Dữ liệu vẫn còn; khi có mạng hãy bấm "Hoàn thành" — nếu đã lưu, app sẽ mở kết quả cũ.',
        );
      }
    }
  }

  Future<bool> _confirmLeave() async {
    if (!_dirty) return true;
    final leave = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Bỏ dữ liệu đang nhập?'),
        content: const Text('Kết quả chưa được lưu sẽ mất.'),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Tiếp tục nhập'),
          ),
          TextButton(
            key: const Key('log-discard'),
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Bỏ'),
          ),
        ],
      ),
    );
    return leave == true;
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    final includedKeys = [for (final e in _draft.included) e.key];

    return PopScope(
      canPop: !_dirty && !_busy,
      onPopInvokedWithResult: (didPop, _) async {
        if (didPop || _busy) return;
        final navigator = Navigator.of(context);
        if (await _confirmLeave() && mounted) {
          _dirty = false;
          navigator.pop();
        }
      },
      child: _runMode
          ? _runScaffold()
          : GymScaffold(
              appBar: GymAppBar(
                eyebrow: _draft.isEdit
                    ? 'SỬA BUỔI TẬP'
                    : _draft.isNewFree
                    ? 'TẬP TỰ DO'
                    : 'GHI NHẬN BUỔI TẬP',
                title: _draft.isEdit
                    ? 'Sửa: ${widget.editing!.summary.workoutName}'
                    : _draft.isNewFree
                    ? 'Ghi buổi tự do'
                    : 'Ghi buổi: ${widget.schedule!.item.workoutDay.name}',
              ),
              body: ListView(
                padding: const EdgeInsets.fromLTRB(16, 16, 16, 32),
                children: [
                  _header(),
                  if (_banner != null) _bannerCard(),
                  if (_err('exercises') != null)
                    Padding(
                      padding: const EdgeInsets.only(top: 10),
                      child: Text(
                        _err('exercises')!,
                        style: TextStyle(color: scheme.error),
                      ),
                    ),
                  for (final e in _draft.exercises)
                    _exerciseCard(e, includedKeys.indexOf(e.key)),
                  if (_draft.isNewFree || _draft.isEdit) ...[
                    if (_draft.exercises.isEmpty)
                      Padding(
                        padding: const EdgeInsets.only(top: 12),
                        child: Text(
                          'Chưa có bài nào. Bấm "Thêm bài" để chọn từ thư viện.',
                          key: const Key('log-empty-hint'),
                          style: TextStyle(color: scheme.onSurfaceVariant),
                        ),
                      ),
                    Padding(
                      padding: const EdgeInsets.only(top: 12),
                      child: OutlinedButton.icon(
                        key: const Key('log-add-exercise'),
                        onPressed: _busy ? null : _addExercise,
                        icon: const Icon(Icons.add_rounded),
                        label: const Text('Thêm bài'),
                      ),
                    ),
                  ],
                  const SizedBox(height: 14),
                  _noteCard(),
                  const SizedBox(height: 16),
                  BusyButton(
                    key: const Key('log-submit'),
                    busy: _busy,
                    onPressed: _submit,
                    label: _draft.isEdit
                        ? 'Lưu thay đổi'
                        : 'Hoàn thành buổi tập',
                  ),
                ],
              ),
            ),
    );
  }

  Widget _bannerCard() {
    final scheme = Theme.of(context).colorScheme;
    return Card(
      key: const Key('log-banner'),
      color: scheme.errorContainer,
      margin: const EdgeInsets.only(top: 12),
      shape: RoundedRectangleBorder(borderRadius: BorderRadius.circular(14)),
      child: Padding(
        padding: const EdgeInsets.all(14),
        child: Text(
          _banner!,
          style: TextStyle(
            color: scheme.onErrorContainer,
            fontWeight: FontWeight.w600,
          ),
        ),
      ),
    );
  }

  Widget _noteCard() => GymCard(
    padding: const EdgeInsets.all(16),
    child: TextField(
      key: const Key('log-note'),
      controller: _note,
      maxLines: 3,
      maxLength: LogLimits.noteMax,
      enabled: !_busy,
      onChanged: (_) => _changed(),
      decoration: gymInputDecoration(
        context,
        labelText: 'Ghi chú (tùy chọn)',
        prefixIcon: Icons.notes_rounded,
      ).copyWith(errorText: _err('note')),
    ),
  );

  // ---- màn thực hiện (theo lịch, docs/47 B4) ----

  Widget _runScaffold() {
    final scheme = Theme.of(context).colorScheme;
    final includedKeys = [for (final e in _draft.included) e.key];
    final count = includedKeys.length;
    return GymScaffold(
      appBar: GymAppBar(
        eyebrow: 'THỰC HIỆN BUỔI TẬP',
        title: widget.schedule!.item.workoutDay.name,
      ),
      bottomNavigationBar: SafeArea(
        minimum: const EdgeInsets.fromLTRB(16, 8, 16, 12),
        child: BusyButton(
          key: const Key('log-submit'),
          busy: _busy,
          onPressed: count == 0 ? null : _submit,
          label: 'Lưu buổi tập ($count bài)',
        ),
      ),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 24),
        children: [
          _runHeader(count),
          if (_banner != null) _bannerCard(),
          if (_err('exercises') != null)
            Padding(
              padding: const EdgeInsets.only(top: 10),
              child: Text(
                _err('exercises')!,
                style: TextStyle(color: scheme.error),
              ),
            ),
          const SizedBox(height: 4),
          for (final e in _draft.exercises)
            _runRow(e, includedKeys.indexOf(e.key)),
          const SizedBox(height: 14),
          _noteCard(),
        ],
      ),
    );
  }

  static String _clock(Duration d) {
    final h = d.inHours;
    final m = d.inMinutes.remainder(60).toString().padLeft(2, '0');
    final sec = d.inSeconds.remainder(60).toString().padLeft(2, '0');
    return h > 0 ? '$h:$m:$sec' : '$m:$sec';
  }

  Widget _runHeader(int count) {
    final theme = Theme.of(context);
    final schedule = widget.schedule!.item;
    final total = _draft.exercises.length;
    final startedAt = _draft.startedAt;
    final elapsed = startedAt == null ? null : _now().difference(startedAt);
    return GymCard(
      padding: const EdgeInsets.all(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Row(
            children: [
              Expanded(
                child: Text(
                  '${viWeekday(schedule.date)}, ${viDate(schedule.date)} · '
                  '${schedule.workoutDay.programName}',
                  style: const TextStyle(
                    fontWeight: FontWeight.w800,
                    fontSize: 15,
                  ),
                ),
              ),
              if (elapsed != null)
                GymPill(
                  key: const Key('run-elapsed'),
                  icon: Icons.timer_outlined,
                  label: _clock(elapsed.isNegative ? Duration.zero : elapsed),
                  color: GymColors.tealAccent,
                ),
            ],
          ),
          const SizedBox(height: 10),
          Row(
            children: [
              Text(
                '$count/$total bài',
                key: const Key('run-progress'),
                style: const TextStyle(
                  fontWeight: FontWeight.w800,
                  color: GymColors.heroMid,
                ),
              ),
              const SizedBox(width: 12),
              Expanded(
                child: ClipRRect(
                  borderRadius: BorderRadius.circular(6),
                  child: LinearProgressIndicator(
                    value: total == 0 ? 0 : count / total,
                    minHeight: 8,
                    color: GymColors.vibrantGreen,
                    backgroundColor: GymColors.vibrantGreen.withValues(
                      alpha: 0.14,
                    ),
                  ),
                ),
              ),
            ],
          ),
          const SizedBox(height: 8),
          Text(
            startedAt != null
                ? 'Tích bài đã tập xong; bấm vào bài để xem hướng dẫn và sửa số hiệp.'
                : 'Ghi muộn cho ngày đã qua: lưu theo ngày của lịch, không ghi giờ.',
            style: theme.textTheme.bodySmall?.copyWith(
              color: theme.colorScheme.onSurfaceVariant,
            ),
          ),
        ],
      ),
    );
  }

  /// Lỗi (từ app hoặc server) của bài thứ [index] trong danh sách gửi, gom thành dòng chữ.
  List<String> _rowErrors(int index) {
    if (index < 0) return const [];
    final prefix = 'exercises[$index]';
    final setPath = RegExp(r'^\.sets\[(\d+)\]');
    return [
      for (final entry in _errors.entries)
        if (entry.key.startsWith('$prefix.'))
          switch (setPath.firstMatch(entry.key.substring(prefix.length))) {
            final m? => 'Hiệp ${int.parse(m.group(1)!) + 1}: ${entry.value}',
            null => entry.value,
          },
    ];
  }

  Widget _runRow(DraftLogExercise e, int index) {
    final scheme = Theme.of(context).colorScheme;
    final errors = _rowErrors(index);
    return Padding(
      key: Key('run-row-${e.key}'),
      padding: const EdgeInsets.only(top: 10),
      child: GymCard(
        padding: EdgeInsets.zero,
        borderColor: e.included
            ? GymColors.vibrantGreen.withValues(alpha: 0.45)
            : null,
        child: InkWell(
          key: Key('run-open-${e.key}'),
          borderRadius: BorderRadius.circular(16),
          onTap: _busy ? null : () => _openRun(e),
          child: Padding(
            padding: const EdgeInsets.fromLTRB(10, 10, 4, 10),
            child: Row(
              children: [
                ExerciseThumbnail(url: e.thumbnailUrl, size: 52),
                const SizedBox(width: 12),
                Expanded(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        e.name,
                        style: const TextStyle(fontWeight: FontWeight.w800),
                      ),
                      const SizedBox(height: 3),
                      Text(
                        runPlanText(e),
                        style: const TextStyle(
                          color: GymColors.heroMid,
                          fontWeight: FontWeight.w600,
                          fontSize: 12.5,
                        ),
                      ),
                      if (e.included && e.adjusted)
                        Padding(
                          padding: const EdgeInsets.only(top: 3),
                          child: Text(
                            'đã chỉnh · ${e.sets.length} hiệp',
                            key: Key('run-adjusted-${e.key}'),
                            style: const TextStyle(
                              color: GymColors.tealAccent,
                              fontWeight: FontWeight.w700,
                              fontSize: 12,
                              fontStyle: FontStyle.italic,
                            ),
                          ),
                        ),
                      for (final message in errors)
                        Padding(
                          padding: const EdgeInsets.only(top: 3),
                          child: Text(
                            message,
                            style: TextStyle(
                              color: scheme.error,
                              fontSize: 12.5,
                            ),
                          ),
                        ),
                    ],
                  ),
                ),
                Checkbox(
                  key: Key('run-check-${e.key}'),
                  activeColor: GymColors.vibrantGreen,
                  value: e.included,
                  onChanged: _busy ? null : (v) => _toggleRun(e, v ?? false),
                ),
              ],
            ),
          ),
        ),
      ),
    );
  }

  Widget _header() {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final hint = theme.textTheme.bodySmall?.copyWith(
      color: GymColors.heroMid,
      fontWeight: FontWeight.w600,
    );
    final startedAt = _draft.startedAt;
    final schedule = widget.schedule?.item;

    final String title;
    final String timeHint;
    if (_draft.isEdit) {
      final d = _draft.workoutDate!;
      title =
          '${viWeekday(d)}, ${viDate(d)}'
          '${_draft.isFreeLog ? ' · Tự do' : ' · ${widget.editing!.summary.programName ?? ''}'}';
      timeHint = 'Ngày tập và giờ đã ghi được giữ nguyên.';
    } else if (_draft.isNewFree) {
      title = 'Buổi tự do, không gắn lịch';
      timeHint = startedAt != null
          ? 'Bắt đầu lúc ${hhmm(startedAt.hour, startedAt.minute)}; '
                'kết thúc tính lúc bấm lưu.'
          : 'Ghi muộn cho ngày đã qua: lưu theo ngày đã chọn, không ghi giờ.';
    } else {
      title =
          '${viWeekday(schedule!.date)}, ${viDate(schedule.date)} · ${schedule.workoutDay.programName}';
      timeHint = startedAt != null
          ? 'Bắt đầu lúc ${hhmm(startedAt.hour, startedAt.minute)}; '
                'kết thúc tính lúc bấm lưu.'
          : 'Ghi muộn cho ngày đã qua: lưu theo ngày của lịch, không ghi giờ.';
    }

    return GymCard(
      padding: const EdgeInsets.all(16),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Text(
            title,
            style: const TextStyle(fontWeight: FontWeight.w800, fontSize: 15),
          ),
          const SizedBox(height: 6),
          Text(timeHint, style: hint),
          const SizedBox(height: 4),
          Text(
            _draft.isEdit
                ? 'Sửa sẽ thay toàn bộ bài và hiệp cũ. Bỏ chọn bài để xóa khỏi buổi.'
                : 'Nhập số lần và mức tạ thực tế (kg, tạ ngoài; 0 nếu không dùng tạ). '
                      'Bỏ chọn bài chưa tập.',
            style: theme.textTheme.bodySmall?.copyWith(
              color: scheme.onSurfaceVariant,
            ),
          ),
          if (_draft.hasName) ...[
            const SizedBox(height: 14),
            TextField(
              key: const Key('log-name'),
              controller: _name,
              enabled: !_busy,
              maxLength: LogLimits.workoutNameMax,
              onChanged: (v) {
                _draft.workoutName = v;
                _changed();
              },
              decoration: gymInputDecoration(
                context,
                labelText: 'Tên buổi tập',
                prefixIcon: Icons.edit_rounded,
              ).copyWith(errorText: _err('workoutName')),
            ),
          ],
          if (_draft.isNewFree) ...[
            const SizedBox(height: 4),
            OutlinedButton.icon(
              key: const Key('log-date'),
              onPressed: _busy ? null : _pickDate,
              icon: const Icon(Icons.event_rounded),
              label: Text(
                'Ngày tập: ${viDate(_draft.workoutDate!)}'
                '${_draft.workoutDate == dateOnly(_now()) ? ' (hôm nay)' : ''}',
              ),
            ),
            if (_err('workoutDate') != null)
              Padding(
                padding: const EdgeInsets.only(top: 6),
                child: Text(
                  _err('workoutDate')!,
                  style: TextStyle(color: scheme.error),
                ),
              ),
          ],
        ],
      ),
    );
  }

  Widget _exerciseCard(DraftLogExercise e, int index) {
    final theme = Theme.of(context);
    final scheme = theme.colorScheme;
    final base = 'exercises[$index]';
    final plan = e.targetSets != null && e.targetReps != null
        ? 'Kế hoạch: ${e.targetSets} hiệp × ${e.targetReps} lần'
        : null;

    return Padding(
      key: Key('log-ex-${e.key}'),
      padding: const EdgeInsets.only(top: 12),
      child: GymCard(
        padding: const EdgeInsets.fromLTRB(8, 6, 12, 12),
        borderColor: e.included
            ? GymColors.vibrantGreen.withValues(alpha: 0.45)
            : null,
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            CheckboxListTile(
              key: Key('log-ex-include-${e.key}'),
              contentPadding: EdgeInsets.zero,
              controlAffinity: ListTileControlAffinity.leading,
              activeColor: GymColors.vibrantGreen,
              value: e.included,
              onChanged: _busy
                  ? null
                  : (v) => setState(() {
                      e.included = v ?? false;
                      _errors = {};
                      _dirty = true;
                    }),
              title: Text(
                e.name,
                style: const TextStyle(fontWeight: FontWeight.w800),
              ),
              subtitle: Text(
                e.included
                    ? (plan ??
                          (_draft.isNewFree || _draft.isEdit
                              ? 'Bỏ chọn để không lưu bài này'
                              : 'Ngoài kế hoạch'))
                    : 'Chưa tập — không lưu',
                style: TextStyle(
                  color: e.included
                      ? GymColors.heroMid
                      : scheme.onSurfaceVariant,
                  fontWeight: FontWeight.w600,
                  fontSize: 12.5,
                ),
              ),
            ),
            if (index >= 0 && _err('$base.exerciseId') != null)
              Padding(
                padding: const EdgeInsets.only(left: 12),
                child: Text(
                  _err('$base.exerciseId')!,
                  style: TextStyle(color: scheme.error),
                ),
              ),
            if (e.included) ...[
              for (var j = 0; j < e.sets.length; j++)
                _setRow(e, e.sets[j], j, '$base.sets[$j]'),
              if (_err('$base.sets') != null)
                Padding(
                  padding: const EdgeInsets.only(left: 12, top: 6),
                  child: Text(
                    _err('$base.sets')!,
                    style: TextStyle(color: scheme.error),
                  ),
                ),
              const SizedBox(height: 8),
              Padding(
                padding: const EdgeInsets.only(left: 8),
                child: Wrap(
                  spacing: 8,
                  children: [
                    FilledButton.tonalIcon(
                      key: Key('log-add-set-${e.key}'),
                      style: FilledButton.styleFrom(
                        backgroundColor: GymColors.vibrantGreen.withValues(
                          alpha: 0.12,
                        ),
                        foregroundColor: GymColors.heroMid,
                        visualDensity: VisualDensity.compact,
                      ),
                      onPressed: _busy || e.sets.length >= LogLimits.maxSets
                          ? null
                          : () => _addSet(e),
                      icon: const Icon(Icons.add_rounded, size: 17),
                      label: const Text('Thêm hiệp'),
                    ),
                    if (e.targetReps != null)
                      TextButton(
                        key: Key('log-fill-${e.key}'),
                        onPressed: _busy ? null : () => _fillPlanned(e),
                        child: Text('Điền ${e.targetReps} lần vào ô trống'),
                      ),
                  ],
                ),
              ),
            ],
          ],
        ),
      ),
    );
  }

  Widget _setRow(DraftLogExercise e, DraftSet s, int j, String path) {
    return Padding(
      key: ValueKey('log-set-${s.key}'),
      padding: const EdgeInsets.only(left: 8, top: 8),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          Container(
            width: 58,
            margin: const EdgeInsets.only(top: 8, right: 8),
            padding: const EdgeInsets.symmetric(vertical: 6),
            alignment: Alignment.center,
            decoration: BoxDecoration(
              color: GymColors.vibrantGreen.withValues(alpha: 0.12),
              borderRadius: BorderRadius.circular(10),
            ),
            child: Text(
              'Hiệp ${j + 1}',
              style: const TextStyle(
                fontWeight: FontWeight.w800,
                fontSize: 12,
                color: GymColors.heroMid,
              ),
            ),
          ),
          Expanded(
            child: TextField(
              key: Key('log-reps-${s.key}'),
              controller: _controller(s.key * 2, s.reps),
              enabled: !_busy,
              keyboardType: TextInputType.number,
              onChanged: (v) {
                s.reps = v;
                _changed();
              },
              decoration:
                  gymInputDecoration(
                    context,
                    labelText: 'Số lần',
                    hintText: e.targetReps?.toString(),
                  ).copyWith(
                    isDense: true,
                    contentPadding: const EdgeInsets.symmetric(
                      horizontal: 12,
                      vertical: 12,
                    ),
                    errorText: _err('$path.reps'),
                    errorMaxLines: 2,
                  ),
            ),
          ),
          const SizedBox(width: 8),
          Expanded(
            child: TextField(
              key: Key('log-kg-${s.key}'),
              controller: _controller(s.key * 2 + 1, s.weight),
              enabled: !_busy,
              keyboardType: const TextInputType.numberWithOptions(
                decimal: true,
              ),
              onChanged: (v) {
                s.weight = v;
                _changed();
              },
              decoration:
                  gymInputDecoration(
                    context,
                    labelText: 'Tạ (kg)',
                    hintText: '0 = không tạ',
                  ).copyWith(
                    isDense: true,
                    contentPadding: const EdgeInsets.symmetric(
                      horizontal: 12,
                      vertical: 12,
                    ),
                    errorText: _err('$path.weightKg'),
                    errorMaxLines: 2,
                  ),
            ),
          ),
          IconButton(
            key: Key('log-remove-set-${s.key}'),
            tooltip: 'Xóa hiệp',
            onPressed: _busy || e.sets.length <= 1
                ? null
                : () => _removeSet(e, s),
            icon: const Icon(Icons.remove_circle_outline_rounded),
          ),
        ],
      ),
    );
  }
}
