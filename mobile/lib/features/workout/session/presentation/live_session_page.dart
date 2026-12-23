import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/format/date_format.dart';
import '../../../../core/network/api_client.dart';
import '../../../../core/network/error_text.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../../exercise/presentation/exercise_detail_page.dart';
import '../../../exercise/presentation/exercise_media.dart';
import '../../log/application/log_refresh.dart';
import '../../log/data/log_api.dart';
import '../../log/presentation/log_format.dart';
import '../../workout_widgets.dart';
import '../application/session_controller.dart';
import '../application/session_draft.dart';
import '../data/session_models.dart';
import 'session_summary_page.dart';

/// MH15/16: buổi tập trực tiếp. Số liệu nhập được lưu nháp trên máy sau mỗi thay đổi;
/// đồng hồ lấy từ giờ server nên không lệch khi app bị tắt rồi mở lại.
class LiveSessionPage extends ConsumerStatefulWidget {
  const LiveSessionPage({super.key});

  @override
  ConsumerState<LiveSessionPage> createState() => _LiveSessionPageState();
}

class _LiveSessionPageState extends ConsumerState<LiveSessionPage> {
  bool _busy = false;
  Map<String, String> _errors = {};

  LiveSessionController get _c => ref.read(liveSessionProvider.notifier);

  void _leave() {
    if (mounted) Navigator.of(context).pop();
  }

  static const _goneText =
      'Buổi tập đã hết hạn (quá 4 giờ) hoặc đã được đóng. Số liệu chưa gửi không được lưu.';

  static bool _isGone(ApiException e) =>
      e.statusCode == 404 || e.code == 'INVALID_STATE_TRANSITION';

  /// Buổi không còn trên server: bỏ trạng thái cục bộ, làm mới lịch/trang chủ rồi rời màn.
  Future<void> _onGone(
    ProviderContainer container,
    String? scheduleId, {
    String message = _goneText,
  }) async {
    await container.read(liveSessionProvider.notifier).dropLocal();
    refreshAfterLogChangeIn(container, scheduleId: scheduleId);
    if (!mounted) return;
    showSnack(context, message);
    _leave();
  }

  Future<void> _run(Future<void> Function() action) async {
    final container = ProviderScope.containerOf(context);
    final scheduleId = ref.read(liveSessionProvider)?.session.scheduleId;
    setState(() => _busy = true);
    try {
      await action();
    } on ApiException catch (e) {
      if (_isGone(e)) {
        await _onGone(container, scheduleId);
      } else if (mounted) {
        showSnack(context, e.message);
      }
    } catch (e) {
      if (mounted) showSnack(context, friendlyError(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _finish() async {
    final s = ref.read(liveSessionProvider);
    if (s == null) return;
    final errors = s.draft.validate(s.session);
    if (errors.isNotEmpty) {
      setState(() => _errors = errors);
      showSnack(context, errors.values.first);
      scrollToFirstError(context);
      return;
    }
    if (s.draft.completedSets == 0) {
      showSnack(context, 'Hãy hoàn thành ít nhất một hiệp, hoặc bỏ buổi.');
      return;
    }
    // Lấy trước khi await: người dùng thoát màn giữa chừng vẫn làm mới được dữ liệu.
    final container = ProviderScope.containerOf(context);
    final scheduleId = s.session.scheduleId;
    setState(() {
      _errors = {};
      _busy = true;
    });
    try {
      final log = await _c.finish();
      refreshAfterLogChangeIn(container, scheduleId: scheduleId);
      if (!mounted) return;
      await Navigator.of(context).pushReplacement(
        MaterialPageRoute(builder: (_) => SessionSummaryPage(log: log)),
      );
    } on ApiException catch (e) {
      final logId = e.details['workoutLogId'];
      if (e.code == 'INVALID_STATE_TRANSITION' && logId is String) {
        // Buổi đã được kết thúc (vd. lần gửi trước mất phản hồi): mở kết quả đã lưu.
        await container.read(liveSessionProvider.notifier).dropLocal();
        refreshAfterLogChangeIn(container, scheduleId: scheduleId);
        if (!mounted) return;
        try {
          final log = await ref.read(logApiProvider).detail(logId);
          if (!mounted) return;
          await Navigator.of(context).pushReplacement(
            MaterialPageRoute(builder: (_) => SessionSummaryPage(log: log)),
          );
        } catch (_) {
          if (!mounted) return;
          showSnack(context, 'Buổi tập đã được lưu trước đó.');
          _leave();
        }
      } else if (_isGone(e)) {
        await _onGone(container, scheduleId);
      } else if (!mounted) {
        return;
      } else if (e.code == 'IDEMPOTENCY_KEY_REUSED') {
        // Cùng khóa nhưng nội dung đã đổi: dùng khóa mới cho lần gửi sau.
        s.draft.finishKey = null;
        showSnack(context, 'Số liệu đã thay đổi, hãy bấm Kết thúc lại.');
      } else {
        setState(
          () => _errors = s.draft.mapServerErrors(s.session, e.fieldErrors),
        );
        showSnack(context, e.message);
        scrollToFirstError(context);
      }
    } on NetworkException catch (e) {
      if (mounted) {
        showSnack(
          context,
          '$e Số liệu đã lưu trên máy, bạn bấm Kết thúc lại được.',
        );
      }
    } catch (e) {
      if (mounted) showSnack(context, friendlyError(e));
    } finally {
      if (mounted) setState(() => _busy = false);
    }
  }

  Future<void> _discard() async {
    final ok = await showDialog<bool>(
      context: context,
      builder: (context) => AlertDialog(
        title: const Text('Bỏ buổi tập?'),
        content: const Text(
          'Số liệu đã nhập sẽ bị xóa và không tạo kết quả hay kỷ lục.',
        ),
        actions: [
          TextButton(
            onPressed: () => Navigator.pop(context, false),
            child: const Text('Tiếp tục tập'),
          ),
          FilledButton(
            key: const Key('session-discard-confirm'),
            onPressed: () => Navigator.pop(context, true),
            child: const Text('Bỏ buổi'),
          ),
        ],
      ),
    );
    if (ok != true || !mounted) return;
    final container = ProviderScope.containerOf(context);
    final scheduleId = ref.read(liveSessionProvider)?.session.scheduleId;
    await _run(() async {
      await _c.discard();
      refreshAfterLogChangeIn(container, scheduleId: scheduleId);
      _leave();
    });
  }

  static final _setErrorKey = RegExp(
    r'^exercises\[(\d+)\]\.sets\[(\d+)\](.*)$',
  );

  /// Người dùng sửa một hiệp: xóa lỗi của đúng hiệp đó.
  void _onSetEdited(int exIndex, int setIndex) {
    if (_errors.isEmpty) return;
    final next = {..._errors}
      ..removeWhere((k, _) {
        final m = _setErrorKey.firstMatch(k);
        return m != null &&
            int.parse(m.group(1)!) == exIndex &&
            int.parse(m.group(2)!) == setIndex;
      });
    if (next.length != _errors.length) setState(() => _errors = next);
  }

  /// Xóa hiệp [setIndex]: bỏ lỗi của hiệp đó và dời chỉ số lỗi các hiệp sau nó.
  void _onSetRemoved(int exIndex, int setIndex) {
    if (_errors.isEmpty) return;
    final next = <String, String>{};
    _errors.forEach((k, v) {
      final m = _setErrorKey.firstMatch(k);
      if (m == null || int.parse(m.group(1)!) != exIndex) {
        next[k] = v;
        return;
      }
      final j = int.parse(m.group(2)!);
      if (j == setIndex) return;
      final nj = j > setIndex ? j - 1 : j;
      next['exercises[$exIndex].sets[$nj]${m.group(3)}'] = v;
    });
    setState(() => _errors = next);
  }

  @override
  Widget build(BuildContext context) {
    final live = ref.watch(liveSessionProvider);
    if (live == null) {
      return GymScaffold(
        appBar: const GymAppBar(title: 'Buổi tập'),
        body: _busy
            ? const Center(child: CircularProgressIndicator())
            : StatusMessage(
                icon: Icons.event_busy_rounded,
                text: 'Không còn buổi tập đang diễn ra. Có thể buổi đã kết thúc hoặc hết hạn.',
                action: FilledButton(
                  key: const Key('session-back'),
                  onPressed: _leave,
                  child: const Text('Quay lại'),
                ),
              ),
      );
    }
    final session = live.session;
    return PopScope(
      // Rời màn không hủy buổi: buổi vẫn chạy trên server, mở lại từ banner "Tiếp tục tập".
      canPop: !_busy,
      child: GymScaffold(
        appBar: GymAppBar(
          eyebrow: session.isPaused ? 'TẠM DỪNG' : 'ĐANG TẬP',
          title: session.title,
          actions: [
            GymGlassAction(
              child: PopupMenuButton<String>(
                key: const Key('session-menu'),
                enabled: !_busy,
                icon: const Icon(Icons.more_vert_rounded),
                onSelected: (_) => _discard(),
                itemBuilder: (_) => const [
                  PopupMenuItem(
                    key: Key('session-discard'),
                    value: 'discard',
                    child: Text('Bỏ buổi tập'),
                  ),
                ],
              ),
            ),
          ],
        ),
        body: ListView(
          padding: const EdgeInsets.fromLTRB(16, 16, 16, 32),
          children: [
            _LiveHeader(
              busy: _busy,
              onPauseResume: () =>
                  _run(session.isPaused ? _c.resume : _c.pause),
            ),
            for (final ex in session.exercises)
              _ExerciseCard(
                exercise: ex,
                index: session.exercises.indexOf(ex),
                errors: _errors,
                onSetEdited: _onSetEdited,
                onSetRemoved: _onSetRemoved,
              ),
            const SizedBox(height: 16),
            TextFormField(
              key: const Key('session-note'),
              initialValue: live.draft.note,
              maxLength: 1000,
              minLines: 1,
              maxLines: 3,
              decoration: gymInputDecoration(
                context,
                labelText: 'Ghi chú buổi tập (không bắt buộc)',
              ),
              onChanged: (v) => _c.edit((d) => d.note = v),
            ),
            const SizedBox(height: 8),
            BusyButton(
              key: const Key('session-finish'),
              busy: _busy,
              onPressed: _finish,
              icon: Icons.flag_rounded,
              label: 'Kết thúc buổi tập',
            ),
          ],
        ),
      ),
    );
  }
}

/// Đồng hồ buổi tập, nút tạm dừng/tiếp tục và đồng hồ nghỉ. Tự tick mỗi giây,
/// không làm dựng lại cả danh sách bài.
class _LiveHeader extends ConsumerStatefulWidget {
  const _LiveHeader({required this.busy, required this.onPauseResume});

  final bool busy;
  final VoidCallback onPauseResume;

  @override
  ConsumerState<_LiveHeader> createState() => _LiveHeaderState();
}

class _LiveHeaderState extends ConsumerState<_LiveHeader> {
  Timer? _timer;

  @override
  void initState() {
    super.initState();
    _timer = Timer.periodic(const Duration(seconds: 1), (_) {
      if (!mounted) return;
      final live = ref.read(liveSessionProvider);
      final end = live?.restEndsAt;
      if (end != null && !end.isAfter(DateTime.now())) {
        HapticFeedback.mediumImpact();
        ref.read(liveSessionProvider.notifier).skipRest();
      }
      setState(() {});
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) {
    final live = ref.watch(liveSessionProvider);
    if (live == null) return const SizedBox.shrink();
    final now = DateTime.now();
    final session = live.session;
    final restMs = live.restEndsAt?.difference(now).inMilliseconds;
    final rest = restMs == null ? null : (restMs + 999) ~/ 1000;
    final scheme = Theme.of(context).colorScheme;
    return Column(
      children: [
        GymCard(
          padding: const EdgeInsets.all(16),
          child: Row(
            children: [
              Expanded(
                child: Column(
                  crossAxisAlignment: CrossAxisAlignment.start,
                  children: [
                    FittedBox(
                      fit: BoxFit.scaleDown,
                      alignment: Alignment.centerLeft,
                      child: Text(
                        clockText(session.elapsedSeconds(now)),
                        key: const Key('session-clock'),
                        style: Theme.of(context).textTheme.displaySmall
                            ?.copyWith(
                              fontWeight: FontWeight.w800,
                              fontFeatures: const [
                                FontFeature.tabularFigures(),
                              ],
                            ),
                      ),
                    ),
                    Text(
                      session.isPaused
                          ? 'Đang tạm dừng · ${live.draft.completedSets} hiệp xong'
                          : '${live.draft.completedSets} hiệp xong',
                      style: TextStyle(color: scheme.onSurfaceVariant),
                    ),
                  ],
                ),
              ),
              FilledButton.tonalIcon(
                key: const Key('session-pause-resume'),
                style: FilledButton.styleFrom(minimumSize: const Size(0, 52)),
                onPressed: widget.busy ? null : widget.onPauseResume,
                icon: Icon(
                  session.isPaused
                      ? Icons.play_arrow_rounded
                      : Icons.pause_rounded,
                ),
                label: Text(session.isPaused ? 'Tiếp tục' : 'Tạm dừng'),
              ),
            ],
          ),
        ),
        if (rest != null && rest > 0)
          Padding(
            padding: const EdgeInsets.only(top: 10),
            child: GymCard(
              cardKey: const Key('session-rest'),
              padding: const EdgeInsets.symmetric(horizontal: 16, vertical: 10),
              borderColor: GymColors.tealAccent,
              child: Wrap(
                alignment: WrapAlignment.spaceBetween,
                crossAxisAlignment: WrapCrossAlignment.center,
                children: [
                  Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      const Icon(
                        Icons.timer_outlined,
                        color: GymColors.tealAccent,
                      ),
                      const SizedBox(width: 8),
                      Text(
                        'Nghỉ ${clockText(rest)}',
                        key: const Key('session-rest-text'),
                        style: const TextStyle(fontWeight: FontWeight.w800),
                      ),
                    ],
                  ),
                  Row(
                    mainAxisSize: MainAxisSize.min,
                    children: [
                      TextButton(
                        key: const Key('session-rest-plus'),
                        onPressed: () =>
                            ref.read(liveSessionProvider.notifier).addRest(15),
                        child: const Text('+15 giây'),
                      ),
                      TextButton(
                        key: const Key('session-rest-skip'),
                        onPressed: () =>
                            ref.read(liveSessionProvider.notifier).skipRest(),
                        child: const Text('Bỏ qua'),
                      ),
                    ],
                  ),
                ],
              ),
            ),
          ),
      ],
    );
  }
}

class _ExerciseCard extends ConsumerWidget {
  const _ExerciseCard({
    required this.exercise,
    required this.index,
    required this.errors,
    required this.onSetEdited,
    required this.onSetRemoved,
  });

  final SessionExercise exercise;
  final int index;
  final Map<String, String> errors;
  final void Function(int exIndex, int setIndex) onSetEdited;
  final void Function(int exIndex, int setIndex) onSetRemoved;

  String _target() {
    final e = exercise;
    final work = e.isDuration
        ? '${e.targetSets} hiệp × ${e.targetDurationSeconds} giây'
        : e.targetRepsMin == null
        ? '${e.targetSets} hiệp'
        : (e.targetRepsMax != null && e.targetRepsMax != e.targetRepsMin)
        ? '${e.targetSets} hiệp × ${e.targetRepsMin}–${e.targetRepsMax} lần'
        : '${e.targetSets} hiệp × ${e.targetRepsMin} lần';
    return '$work · nghỉ ${e.restSeconds} giây';
  }

  String? _last() {
    final p = exercise.lastPerformance;
    if (p == null || p.sets.isEmpty) return null;
    final parts = [
      for (final set in p.sets)
        if (set.reps == null)
          set.weightKg == null ? 'đã tập' : '${kgText(set.weightKg!)} kg'
        else
          '${set.reps}×${set.weightKg == null ? '—' : kgText(set.weightKg!)}',
    ];
    final parsed = p.date == null ? null : DateTime.tryParse(p.date!);
    final day = parsed == null
        ? null
        : viDayMonth(parsed.isUtc ? parsed.toLocal() : parsed);
    return 'Lần trước${day == null ? '' : ' ($day)'}: ${parts.join(', ')}';
  }

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    final live = ref.watch(liveSessionProvider);
    final entry = live?.draft.entry(exercise.exerciseId);
    if (entry == null) return const SizedBox.shrink();
    final c = ref.read(liveSessionProvider.notifier);
    final scheme = Theme.of(context).colorScheme;
    final last = _last();
    return Padding(
      padding: const EdgeInsets.only(top: 12),
      child: GymCard(
        cardKey: Key('session-ex-${exercise.exerciseId}'),
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.start,
          children: [
            InkWell(
              key: Key('session-ex-open-${exercise.exerciseId}'),
              borderRadius: BorderRadius.circular(10),
              onTap: () => Navigator.of(context).push(
                MaterialPageRoute<void>(
                  builder: (_) => ExerciseDetailPage(
                    id: exercise.exerciseId,
                    title: exercise.displayName,
                  ),
                ),
              ),
              child: Row(
                children: [
                  ExerciseThumbnail(url: exercise.thumbnailUrl, size: 52),
                  const SizedBox(width: 12),
                  Expanded(
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.start,
                      children: [
                        Text(
                          '${exercise.sortOrder}. ${exercise.displayName}',
                          style: const TextStyle(
                            fontWeight: FontWeight.w800,
                            fontSize: 16,
                          ),
                        ),
                        Text(
                          _target(),
                          style: TextStyle(color: scheme.onSurfaceVariant),
                        ),
                      ],
                    ),
                  ),
                  Icon(
                    Icons.info_outline_rounded,
                    size: 20,
                    color: scheme.onSurfaceVariant,
                  ),
                ],
              ),
            ),
            if (last != null)
              Text(
                last,
                style: TextStyle(
                  color: scheme.onSurfaceVariant,
                  fontSize: 12.5,
                ),
              ),
            if (exercise.note != null)
              Text(
                'Ghi chú: ${exercise.note}',
                style: const TextStyle(fontSize: 12.5),
              ),
            const SizedBox(height: 10),
            _SetHeader(isDuration: exercise.isDuration),
            for (var j = 0; j < entry.sets.length; j++)
              _SetRow(
                key: ObjectKey(entry.sets[j]),
                exercise: exercise,
                set: entry.sets[j],
                number: j + 1,
                path: 'exercises[$index].sets[$j]',
                errors: errors,
                onToggle: () => c.toggleSet(exercise.exerciseId, j),
                onChanged: () {
                  onSetEdited(index, j);
                  c.edit((_) {});
                },
                onRemove: entry.sets.length <= 1
                    ? null
                    : () {
                        onSetRemoved(index, j);
                        c.edit(
                          (d) => d.entry(exercise.exerciseId)!.sets.removeAt(j),
                        );
                      },
              ),
            Align(
              alignment: Alignment.centerLeft,
              child: TextButton.icon(
                key: Key('session-add-set-${exercise.exerciseId}'),
                onPressed: entry.sets.length >= 20
                    ? null
                    : () => c.edit((d) {
                        final sets = d.entry(exercise.exerciseId)!.sets;
                        final prev = sets.isEmpty ? null : sets.last;
                        sets.add(
                          SetEntry(
                            reps: prev?.reps ?? '',
                            weight: prev?.weight ?? '',
                            duration: prev?.duration ?? '',
                          ),
                        );
                      }),
                icon: const Icon(Icons.add_rounded, size: 18),
                label: const Text('Thêm hiệp'),
              ),
            ),
          ],
        ),
      ),
    );
  }
}

class _SetRow extends StatelessWidget {
  const _SetRow({
    super.key,
    required this.exercise,
    required this.set,
    required this.number,
    required this.path,
    required this.errors,
    required this.onToggle,
    required this.onChanged,
    this.onRemove,
  });

  final SessionExercise exercise;
  final SetEntry set;
  final int number;
  final String path;
  final Map<String, String> errors;
  final VoidCallback onToggle;
  final VoidCallback onChanged;
  final VoidCallback? onRemove;

  Widget _field(
    String key,
    String label,
    String unit,
    String value,
    ValueChanged<String> onText,
    String? error, {
    bool decimal = false,
  }) => Expanded(
    child: TextFormField(
      key: Key('$path.$key'),
      initialValue: value,
      keyboardType: TextInputType.numberWithOptions(decimal: decimal),
      inputFormatters: [
        FilteringTextInputFormatter.allow(
          decimal ? RegExp(r'[0-9.,]') : RegExp(r'[0-9]'),
        ),
        LengthLimitingTextInputFormatter(decimal ? 6 : 4),
      ],
      textAlign: TextAlign.center,
      style: const TextStyle(fontSize: 17, fontWeight: FontWeight.w700),
      // Nhãn nằm ở hàng tiêu đề (_SetHeader): ô chỉ còn số, không bị cắt chữ khi hẹp.
      decoration: InputDecoration(
        isDense: true,
        hintText: '–',
        hintStyle: const TextStyle(fontSize: 15, fontWeight: FontWeight.w400),
        contentPadding: const EdgeInsets.symmetric(horizontal: 6, vertical: 10),
        errorText: error,
        errorMaxLines: 3,
      ),
      onChanged: (v) {
        onText(v);
        onChanged();
      },
    ),
  );

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return AnimatedContainer(
      duration: const Duration(milliseconds: 180),
      margin: const EdgeInsets.symmetric(vertical: 3),
      padding: const EdgeInsets.symmetric(vertical: 4),
      decoration: BoxDecoration(
        color: set.done
            ? scheme.primaryContainer.withValues(alpha: 0.45)
            : null,
        borderRadius: BorderRadius.circular(10),
      ),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          SizedBox(
            width: _SetHeader.numberWidth,
            height: 44,
            child: Center(
              child: Text(
                '$number',
                style: const TextStyle(fontWeight: FontWeight.w800),
              ),
            ),
          ),
          if (exercise.isDuration)
            _field(
              'durationSeconds',
              'Thời lượng',
              'giây',
              set.duration,
              (v) => set.duration = v,
              errors['$path.durationSeconds'],
            )
          else
            _field(
              'reps',
              'Số lần',
              'lần',
              set.reps,
              (v) => set.reps = v,
              errors['$path.reps'],
            ),
          const SizedBox(width: 8),
          _field(
            'weightKg',
            'Tạ',
            'kg',
            set.weight,
            (v) => set.weight = v,
            errors['$path.weightKg'],
            decimal: true,
          ),
          SizedBox(
            width: _SetHeader.doneWidth,
            height: 44,
            child: Center(
              child: Checkbox(
                key: Key('$path.done'),
                visualDensity: VisualDensity.compact,
                value: set.done,
                onChanged: (_) => onToggle(),
              ),
            ),
          ),
          SizedBox(
            width: _SetHeader.removeWidth,
            height: 44,
            child: onRemove == null
                ? null
                : IconButton(
                    tooltip: 'Xóa hiệp',
                    visualDensity: VisualDensity.compact,
                    padding: EdgeInsets.zero,
                    onPressed: onRemove,
                    icon: const Icon(Icons.close_rounded, size: 18),
                  ),
          ),
        ],
      ),
    );
  }
}

/// Tiêu đề cột cho các hiệp: nhãn ghi một lần, ô nhập chỉ còn số.
class _SetHeader extends StatelessWidget {
  const _SetHeader({required this.isDuration});

  static const numberWidth = 40.0;
  static const doneWidth = 44.0;
  static const removeWidth = 32.0;

  final bool isDuration;

  @override
  Widget build(BuildContext context) {
    final style = TextStyle(
      fontSize: 12,
      fontWeight: FontWeight.w600,
      color: Theme.of(context).colorScheme.onSurfaceVariant,
    );
    Widget cell(String text) => Text(
      text,
      textAlign: TextAlign.center,
      maxLines: 2,
      overflow: TextOverflow.ellipsis,
      style: style,
    );
    return Padding(
      padding: const EdgeInsets.only(bottom: 2),
      child: Row(
        crossAxisAlignment: CrossAxisAlignment.end,
        children: [
          SizedBox(width: numberWidth, child: cell('Hiệp')),
          Expanded(child: cell(isDuration ? 'Thời gian (giây)' : 'Số lần')),
          const SizedBox(width: 8),
          Expanded(child: cell('Tạ (kg)')),
          SizedBox(width: doneWidth, child: cell('Xong')),
          const SizedBox(width: removeWidth),
        ],
      ),
    );
  }
}
