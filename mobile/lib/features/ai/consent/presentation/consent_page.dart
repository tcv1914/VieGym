import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../../core/network/api_client.dart';
import '../../../../core/network/error_text.dart';
import '../../../../core/theme/app_colors.dart';
import '../../../../core/ui/gym_ui.dart';
import '../../../workout/workout_widgets.dart';
import '../../insight/application/insight_providers.dart';
import '../application/consent_providers.dart';
import '../data/consent_api.dart';

/// MH30/31: giải thích dữ liệu AI dùng, Đồng ý / Không đồng ý. Pop `true` nếu cá nhân hóa đang bật
/// sau khi lưu, `false` nếu tắt, null nếu thoát không chọn.
class ConsentPage extends ConsumerStatefulWidget {
  const ConsentPage({super.key, this.source = ConsentSource.settings});

  final ConsentSource source;

  @override
  ConsumerState<ConsentPage> createState() => _ConsentPageState();
}

class _ConsentPageState extends ConsumerState<ConsentPage> {
  bool _saving = false;
  String? _error;

  static const _used = [
    'Hồ sơ sức khỏe: chiều cao, cân nặng, mục tiêu, mức hoạt động',
    'Thực đơn và lượng dinh dưỡng đã ghi',
    'Lịch tập và các buổi tập đã hoàn thành',
    'Lịch sử cân nặng',
    'Sở thích ăn uống và tập luyện của bạn',
  ];

  Future<void> _submit(bool enabled) async {
    setState(() {
      _saving = true;
      _error = null;
    });
    try {
      // Dùng đúng phiên bản điều khoản server đang áp dụng.
      final current = await ref.read(consentProvider.future);
      if (!mounted) return;
      await ref
          .read(consentApiProvider)
          .put(
            enabled: enabled,
            consentVersion: current.consentVersion,
            source: widget.source,
          );
      if (!mounted) return;
      ref.invalidate(consentProvider);
      if (enabled != current.enabled) {
        ref.invalidate(trainingInsightProvider);
        ref.invalidate(healthInsightProvider);
        ref.invalidate(nutritionInsightProvider);
      }
      Navigator.of(context).pop(enabled);
    } on ApiException catch (e) {
      if (!mounted) return;
      if (e.code == 'CONSENT_VERSION_MISMATCH') {
        // Điều khoản vừa đổi: tải lại bản mới và để người dùng xác nhận lại.
        ref.invalidate(consentProvider);
        _error =
            'Điều khoản AI đã được cập nhật. Vui lòng đọc lại và chọn lần nữa.';
      } else {
        _error = e.message;
      }
    } catch (e) {
      _error = friendlyError(e);
    } finally {
      if (mounted) setState(() => _saving = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final async = ref.watch(consentProvider);
    final consent = async.value;
    final theme = Theme.of(context);

    return GymScaffold(
      appBar: const GymAppBar(
        eyebrow: 'QUYỀN RIÊNG TƯ',
        title: 'Cá nhân hóa AI',
      ),
      body: async.isLoading && consent == null
          ? const Center(child: CircularProgressIndicator())
          : consent == null
          ? ErrorRetry(
              error: async.error ?? 'Không tải được',
              onRetry: () => ref.invalidate(consentProvider),
            )
          : ListView(
              key: const Key('consent-page'),
              padding: const EdgeInsets.fromLTRB(16, 16, 16, 32),
              children: [
                GymCard(
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.start,
                    children: [
                      Text(
                        consent.enabled
                            ? 'Cá nhân hóa AI đang BẬT'
                            : 'Cá nhân hóa AI đang TẮT',
                        key: const Key('consent-status'),
                        style: theme.textTheme.titleMedium?.copyWith(
                          fontWeight: FontWeight.w800,
                          color: consent.enabled
                              ? AppColors.primary
                              : theme.colorScheme.onSurface,
                        ),
                      ),
                      const SizedBox(height: 10),
                      const Text(
                        'Khi bạn đồng ý, AI Coach sẽ đọc các dữ liệu sau của bạn để '
                        'trả lời và gợi ý đúng với tình trạng thực tế:',
                      ),
                      const SizedBox(height: 8),
                      for (final u in _used)
                        Padding(
                          padding: const EdgeInsets.only(bottom: 4),
                          child: Row(
                            crossAxisAlignment: CrossAxisAlignment.start,
                            children: [
                              const Icon(
                                Icons.check_circle_outline_rounded,
                                size: 18,
                                color: AppColors.primary,
                              ),
                              const SizedBox(width: 8),
                              Expanded(child: Text(u)),
                            ],
                          ),
                        ),
                      const SizedBox(height: 10),
                      const Text(
                        'Nếu không đồng ý, bạn vẫn hỏi AI được ở chế độ kiến thức chung: '
                        'AI không đọc dữ liệu cá nhân và không đưa ra gợi ý riêng cho bạn. '
                        'Bạn có thể đổi lựa chọn bất cứ lúc nào ở Cá nhân > Cá nhân hóa AI; '
                        'thay đổi có hiệu lực ngay với câu hỏi kế tiếp. '
                        'AI chỉ tham khảo, không thay thế bác sĩ hay chuyên gia.',
                      ),
                      const SizedBox(height: 6),
                      Text(
                        'Phiên bản điều khoản ${consent.consentVersion}',
                        style: theme.textTheme.bodySmall,
                      ),
                    ],
                  ),
                ),
                if (_error != null) ...[
                  const SizedBox(height: 12),
                  Text(
                    _error!,
                    key: const Key('consent-error'),
                    style: TextStyle(color: theme.colorScheme.error),
                  ),
                ],
                const SizedBox(height: 16),
                FilledButton(
                  key: const Key('consent-accept'),
                  onPressed: _saving ? null : () => _submit(true),
                  child: Text(consent.enabled ? 'Giữ bật' : 'Đồng ý'),
                ),
                const SizedBox(height: 10),
                OutlinedButton(
                  key: const Key('consent-decline'),
                  onPressed: _saving ? null : () => _submit(false),
                  child: Text(
                    consent.enabled ? 'Tắt cá nhân hóa' : 'Không đồng ý',
                  ),
                ),
              ],
            ),
    );
  }
}

/// Mở màn đồng ý; trả `true` khi người dùng bật cá nhân hóa.
Future<bool?> openConsentPage(
  BuildContext context, {
  ConsentSource source = ConsentSource.settings,
}) => Navigator.of(context).push<bool>(
  MaterialPageRoute<bool>(builder: (_) => ConsentPage(source: source)),
);

/// Lời mời bật cá nhân hóa AI (thay cho thẻ coach khi consent tắt).
class ConsentInviteCard extends StatelessWidget {
  const ConsentInviteCard({super.key, required this.onChanged});

  /// Gọi sau khi màn đồng ý đóng với lựa chọn bật.
  final VoidCallback onChanged;

  @override
  Widget build(BuildContext context) => Column(
    key: const Key('ai-consent-invite'),
    crossAxisAlignment: CrossAxisAlignment.start,
    children: [
      const Text(
        'Bật cá nhân hóa AI để nhận nhắc nhở, đánh giá và gợi ý dựa trên '
        'hồ sơ, thực đơn và buổi tập của bạn.',
      ),
      const SizedBox(height: 8),
      FilledButton.tonal(
        key: const Key('ai-consent-enable'),
        onPressed: () async {
          final enabled = await openConsentPage(context);
          if (enabled == true) onChanged();
        },
        child: const Text('Bật cá nhân hóa AI'),
      ),
    ],
  );
}
