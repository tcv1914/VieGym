import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/api_client.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../consent/presentation/consent_page.dart';
import '../../../onboarding/presentation/onboarding_flow.dart';
import '../../../workout/workout_widgets.dart';
import '../../presentation/coach_text.dart';
import '../data/insight_models.dart';
import 'insight_errors.dart';

IconData _reminderIcon(String type) => switch (type) {
  'TODAY_SESSION' => Icons.today_rounded,
  'MISSED_SESSIONS' => Icons.event_busy_rounded,
  'STREAK' => Icons.local_fire_department_rounded,
  'NEW_PR' => Icons.emoji_events_rounded,
  'NO_SCHEDULE_NEXT_WEEK' => Icons.event_note_rounded,
  'MISSING_MEAL' => Icons.restaurant_rounded,
  'KCAL_LOW' || 'KCAL_HIGH' => Icons.local_dining_rounded,
  'PROTEIN_LOW' => Icons.egg_alt_rounded,
  _ => Icons.notifications_none_rounded,
};

String _hhmm(DateTime t) =>
    '${t.hour.toString().padLeft(2, '0')}:${t.minute.toString().padLeft(2, '0')}';

/// Thân thẻ "Huấn luyện viên AI" dùng chung cho Tập luyện và Thực đơn.
/// Nhắc nhở (tính bằng code) luôn hiện khi có; phần AI ẩn khi AI tắt.
class CoachCard extends ConsumerStatefulWidget {
  const CoachCard({
    super.key,
    required this.insight,
    required this.onRetry,
    this.onRefresh,
    this.onSuggest,
    this.suggestLabel,
    required this.onProfileFilled,
    this.title = 'Huấn luyện viên AI',
    this.subtitle,
    this.cardKey = const Key('coach-card'),
    this.emptyText,
    this.emptyKey,
  });

  final AsyncValue<Insight> insight;
  final VoidCallback onRetry;

  /// Có thì thẻ hiện khung đánh giá AI kèm nút "Đánh giá lại"; không có thì chỉ nhắc nhở
  /// (+ gợi ý). Ném lỗi khi thất bại (thẻ tự báo).
  final Future<void> Function()? onRefresh;

  /// Nút gợi ý chỉ hiện khi có cả [onSuggest] và [suggestLabel].
  final VoidCallback? onSuggest;
  final String? suggestLabel;
  final VoidCallback onProfileFilled;
  final String title;
  final String? subtitle;
  final Key cardKey;

  /// Hiện khi không có nhắc nhở/đánh giá/lỗi và server báo chưa đủ dữ liệu (`hasActivePlan` false).
  final String? emptyText;
  final Key? emptyKey;

  @override
  ConsumerState<CoachCard> createState() => _CoachCardState();
}

class _CoachCardState extends ConsumerState<CoachCard> {
  bool _refreshing = false;

  Future<void> _refresh() async {
    setState(() => _refreshing = true);
    try {
      await widget.onRefresh?.call();
    } catch (e) {
      if (mounted) showSnack(context, insightErrorText(e));
    } finally {
      if (mounted) setState(() => _refreshing = false);
    }
  }

  Future<void> _fillProfile() async {
    await Navigator.of(context)
        .push(MaterialPageRoute(builder: (ctx) => OnboardingFlow(onFinished: () => Navigator.of(ctx).pop())));
    if (mounted) widget.onProfileFilled();
  }

  @override
  Widget build(BuildContext context) {
    final body = widget.insight.when(
      skipLoadingOnRefresh: true,
      loading: () => const _Skeleton(),
      error: (e, _) => _errorBody(context, e),
      data: (data) => _dataBody(context, data),
    );
    if (body == null) return const SizedBox.shrink();
    return Padding(
      padding: const EdgeInsets.only(bottom: 12),
      child: GymCard(
        cardKey: widget.cardKey,
        padding: const EdgeInsets.all(14),
        child: Column(
          crossAxisAlignment: CrossAxisAlignment.stretch,
          children: [
            GymSectionHeader(
              icon: Icons.auto_awesome_rounded,
              title: widget.title,
            ),
            if (widget.subtitle != null) ...[
              const SizedBox(height: 4),
              Text(
                widget.subtitle!,
                style: Theme.of(context).textTheme.bodySmall,
              ),
            ],
            const SizedBox(height: 10),
            body,
          ],
        ),
      ),
    );
  }

  Widget? _errorBody(BuildContext context, Object e) {
    if (e is ApiException && e.code == 'PROFILE_REQUIRED') {
      return Column(
        key: const Key('coach-profile-required'),
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          const Text(
            'Hãy điền hồ sơ sức khỏe để AI nhắc nhở và gợi ý cho bạn.',
          ),
          const SizedBox(height: 8),
          FilledButton.tonal(
            key: const Key('coach-fill-profile'),
            onPressed: _fillProfile,
            child: const Text('Điền hồ sơ sức khỏe'),
          ),
        ],
      );
    }
    if (e is ApiException && e.code == 'AI_DISABLED') return null;
    if (e is ApiException && e.code == 'AI_CONSENT_REQUIRED') {
      return ConsentInviteCard(onChanged: widget.onRetry);
    }
    return Row(
      key: const Key('coach-error'),
      children: [
        Expanded(child: Text(insightErrorText(e))),
        TextButton(onPressed: widget.onRetry, child: const Text('Thử lại')),
      ],
    );
  }

  Widget? _dataBody(BuildContext context, Insight data) {
    if (!data.personalizationEnabled) {
      return ConsentInviteCard(onChanged: widget.onRetry);
    }
    final aiOff = data.evaluationError == 'AI_DISABLED';
    final evaluation = data.evaluation;
    final children = <Widget>[
      for (final r in data.reminders)
        Padding(
          padding: const EdgeInsets.only(bottom: 6),
          child: Row(
            key: Key('coach-reminder-${r.type}'),
            crossAxisAlignment: CrossAxisAlignment.start,
            children: [
              Icon(
                _reminderIcon(r.type),
                size: 18,
                color: GymColors.vibrantGreen,
              ),
              const SizedBox(width: 8),
              Expanded(
                child: Text(
                  r.message,
                  style: const TextStyle(fontWeight: FontWeight.w600),
                ),
              ),
            ],
          ),
        ),
    ];
    if (!aiOff && widget.onRefresh != null && evaluation != null) {
      children.add(_evaluation(context, data, evaluation));
    } else if (!aiOff && widget.onRefresh != null && data.evaluationError != null) {
      children.add(
        Padding(
          padding: const EdgeInsets.only(top: 2),
          child: Text(
            insightCodeText(data.evaluationError),
            key: const Key('coach-evaluation-error'),
            style: TextStyle(color: Theme.of(context).hintColor),
          ),
        ),
      );
    }
    if (!aiOff &&
        data.canSuggest &&
        widget.onSuggest != null &&
        widget.suggestLabel != null) {
      children.add(
        Padding(
          padding: const EdgeInsets.only(top: 8),
          child: FilledButton.icon(
            key: const Key('coach-suggest'),
            onPressed: widget.onSuggest,
            icon: const Icon(Icons.auto_awesome_rounded, size: 18),
            label: Text(widget.suggestLabel!),
          ),
        ),
      );
    }
    if (children.isEmpty &&
        widget.emptyText != null &&
        !data.hasActivePlan &&
        data.evaluation == null &&
        data.evaluationError == null) {
      return Text(
        widget.emptyText!,
        key: widget.emptyKey,
        style: TextStyle(color: Theme.of(context).hintColor),
      );
    }
    if (children.isEmpty) return null;
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: children,
    );
  }

  Widget _evaluation(BuildContext context, Insight data, InsightEvaluation e) {
    // refreshesLeft < 0: server tắt hạn mức, không giới hạn.
    final canRefresh = data.refreshesLeft != 0 && !_refreshing;
    return Container(
      key: const Key('coach-evaluation'),
      margin: const EdgeInsets.only(top: 4),
      padding: const EdgeInsets.all(12),
      decoration: BoxDecoration(
        color: GymColors.vibrantGreen.withValues(alpha: 0.08),
        borderRadius: BorderRadius.circular(14),
      ),
      child: Column(
        crossAxisAlignment: CrossAxisAlignment.start,
        children: [
          CoachText(e.summary),
          for (final p in e.points)
            Padding(
              padding: const EdgeInsets.only(top: 4),
              child: CoachText(p.startsWith('•') ? p : '• $p'),
            ),
          const SizedBox(height: 8),
          Row(
            children: [
              Expanded(
                child: Text(
                  'cập nhật ${_hhmm(e.generatedAt)}',
                  key: const Key('coach-updated'),
                  style: Theme.of(context).textTheme.bodySmall,
                ),
              ),
              TextButton.icon(
                key: const Key('coach-refresh'),
                onPressed: canRefresh ? _refresh : null,
                icon: _refreshing
                    ? const SizedBox(
                        width: 14,
                        height: 14,
                        child: CircularProgressIndicator(strokeWidth: 2),
                      )
                    : const Icon(Icons.refresh_rounded, size: 18),
                label: Text(
                  data.refreshesLeft < 0
                      ? 'Đánh giá lại'
                      : data.refreshesLeft > 0
                      ? 'Đánh giá lại (còn ${data.refreshesLeft})'
                      : 'Hết lượt đánh giá lại',
                ),
              ),
            ],
          ),
        ],
      ),
    );
  }
}

class _Skeleton extends StatelessWidget {
  const _Skeleton();

  @override
  Widget build(BuildContext context) {
    final color = Theme.of(context).colorScheme.outlineVariant
        .withValues(alpha: 0.4);
    Widget bar(double w) => Container(
      width: w,
      height: 12,
      margin: const EdgeInsets.only(bottom: 8),
      decoration: BoxDecoration(
        color: color,
        borderRadius: BorderRadius.circular(6),
      ),
    );
    return Column(
      key: const Key('coach-skeleton'),
      crossAxisAlignment: CrossAxisAlignment.start,
      children: [bar(220), bar(160), bar(190)],
    );
  }
}
