import 'dart:async';

import 'package:flutter/material.dart';
import 'package:flutter/services.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_client.dart';
import '../../../core/network/error_text.dart';
import '../application/auth_controller.dart';
import '../data/auth_api.dart';
import '../data/auth_models.dart';
import 'auth_errors.dart';
import 'auth_widgets.dart';

/// Nhập mã OTP 6 số. REGISTER: xác thực xong là đăng nhập (AuthGate đổi màn, trang này tự
/// đóng cùng các màn đăng ký phía dưới). PASSWORD_RESET: pop trả về `resetProof` (String).
class OtpPage extends ConsumerStatefulWidget {
  const OtpPage({super.key, required this.challenge});

  final OtpChallenge challenge;

  @override
  ConsumerState<OtpPage> createState() => _OtpPageState();
}

class _OtpPageState extends ConsumerState<OtpPage> {
  static const _defaultCooldown = 60;

  final _formKey = GlobalKey<FormState>();
  final _code = TextEditingController();
  late OtpChallenge _challenge = widget.challenge;
  late int _cooldown = _challenge.cooldownSeconds();
  Timer? _timer;
  bool _busy = false;
  bool _resending = false;
  String? _error;
  String? _info;

  bool get _isRegister => _challenge.purpose == 'REGISTER';

  @override
  void initState() {
    super.initState();
    _timer = Timer.periodic(const Duration(seconds: 1), (_) {
      if (_cooldown > 0 && mounted) setState(() => _cooldown--);
    });
  }

  @override
  void dispose() {
    _timer?.cancel();
    _code.dispose();
    super.dispose();
  }

  Future<void> _verify() async {
    FocusScope.of(context).unfocus();
    if (_busy || !_formKey.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _error = null;
      _info = null;
    });
    final navigator = Navigator.of(context);
    try {
      final code = _code.text.trim();
      if (_isRegister) {
        await ref
            .read(authControllerProvider.notifier)
            .verifyRegisterOtp(_challenge.challengeId, code);
        // Đã đăng nhập: bỏ các màn đăng ký/đăng nhập đang nằm trên AuthGate.
        navigator.popUntil((route) => route.isFirst);
        return;
      }
      final result = await ref.read(authApiProvider).verifyOtp(
            challengeId: _challenge.challengeId,
            purpose: _challenge.purpose,
            code: code,
          );
      final proof = result.resetProof;
      if (proof == null) {
        throw ApiException('Không nhận được xác nhận từ máy chủ.');
      }
      navigator.pop(proof);
    } catch (e) {
      if (!mounted) return;
      setState(() {
        _busy = false;
        _error = e is ApiException || e is NetworkException
            ? authErrorMessage(e)
            : _isRegister
            ? 'Không lưu được phiên đăng nhập trên máy, vui lòng thử lại.'
            : friendlyError(e, fallback: 'Không xác thực được mã, vui lòng thử lại.');
      });
    }
  }

  Future<void> _resend() async {
    if (_busy || _resending || _cooldown > 0) return;
    setState(() {
      _resending = true;
      _error = null;
      _info = null;
    });
    try {
      final next = await ref.read(authApiProvider).resendOtp(
            challengeId: _challenge.challengeId,
            purpose: _challenge.purpose,
          );
      if (!mounted) return;
      setState(() {
        _challenge = next;
        _cooldown = next.cooldownSeconds() > 0
            ? next.cooldownSeconds()
            : _defaultCooldown;
        _info = 'Đã gửi lại mã xác thực.';
      });
    } on ApiException catch (e) {
      if (!mounted) return;
      setState(() {
        if (e.statusCode == 429 || e.code == 'OTP_COOLDOWN') {
          final at = DateTime.tryParse(
              e.details['resendAvailableAt']?.toString() ?? '');
          final fromAt = at?.difference(DateTime.now()).inSeconds.clamp(1, 3600);
          _cooldown = e.retryAfterSeconds ?? fromAt ?? _defaultCooldown;
          _error = 'Vui lòng đợi $_cooldown giây trước khi gửi lại mã.';
        } else {
          _error = friendlyError(e);
        }
      });
    } catch (e) {
      if (mounted) setState(() => _error = friendlyError(e));
    } finally {
      if (mounted) setState(() => _resending = false);
    }
  }

  @override
  Widget build(BuildContext context) {
    final scheme = Theme.of(context).colorScheme;
    return Scaffold(
      body: GestureDetector(
        behavior: HitTestBehavior.translucent,
        onTap: () => FocusScope.of(context).unfocus(),
        child: SingleChildScrollView(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              AuthGymHeader(
                compact: true,
                showBackButton: true,
                badgeText: _isRegister ? 'XÁC THỰC TÀI KHOẢN' : 'KHÔI PHỤC MẬT KHẨU',
                icon: Icons.mark_email_read_outlined,
                title: 'Nhập mã xác thực',
                subtitle: 'Mã gồm 6 chữ số đã được gửi tới email của bạn.',
              ),
              SafeArea(
                top: false,
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(24, 24, 24, 24),
                  child: Form(
                    key: _formKey,
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        Text(
                          _challenge.maskedDestination,
                          key: const Key('otp-masked'),
                          textAlign: TextAlign.center,
                          style: const TextStyle(
                              fontSize: 16, fontWeight: FontWeight.w700),
                        ),
                        const SizedBox(height: 16),
                        TextFormField(
                          key: const Key('otp-code'),
                          controller: _code,
                          enabled: !_busy,
                          keyboardType: TextInputType.number,
                          textAlign: TextAlign.center,
                          maxLength: 6,
                          inputFormatters: [
                            FilteringTextInputFormatter.digitsOnly,
                          ],
                          autofillHints: const [AutofillHints.oneTimeCode],
                          style: const TextStyle(
                            fontSize: 24,
                            letterSpacing: 8,
                            fontWeight: FontWeight.w800,
                          ),
                          decoration: authInputDecoration(
                            context,
                            labelText: 'Mã 6 chữ số',
                            hintText: '000000',
                            prefixIcon: Icons.pin_outlined,
                          ).copyWith(counterText: ''),
                          validator: (v) =>
                              RegExp(r'^\d{6}$').hasMatch(v?.trim() ?? '')
                                  ? null
                                  : 'Mã gồm 6 chữ số',
                          onFieldSubmitted: (_) => _verify(),
                        ),
                        const SizedBox(height: 16),
                        if (_error != null) ...[
                          AuthNoticeBanner(
                              message: _error!, textKey: const Key('otp-error')),
                          const SizedBox(height: 12),
                        ],
                        if (_info != null) ...[
                          AuthNoticeBanner(
                              message: _info!,
                              isError: false,
                              textKey: const Key('otp-info')),
                          const SizedBox(height: 12),
                        ],
                        AuthPrimaryButton(
                          buttonKey: const Key('otp-submit'),
                          label: 'Xác nhận',
                          icon: Icons.check_circle_outline_rounded,
                          busy: _busy,
                          onPressed: _verify,
                        ),
                        const SizedBox(height: 12),
                        Center(
                          child: _cooldown > 0
                              ? Text(
                                  'Gửi lại mã sau ${_cooldown}s',
                                  key: const Key('otp-countdown'),
                                  style: TextStyle(
                                      color: scheme.onSurfaceVariant),
                                )
                              : TextButton.icon(
                                  key: const Key('otp-resend'),
                                  onPressed:
                                      _busy || _resending ? null : _resend,
                                  icon: const Icon(Icons.refresh_rounded,
                                      size: 18),
                                  label: const Text('Gửi lại mã'),
                                ),
                        ),
                      ],
                    ),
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
