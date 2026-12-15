import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_client.dart';
import '../data/auth_api.dart';
import 'auth_errors.dart';
import 'auth_widgets.dart';
import 'otp_page.dart';
import 'reset_password_page.dart';

/// UC11: email → OTP (PASSWORD_RESET) → mật khẩu mới. Thông báo sau bước 1 luôn trung tính,
/// không cho biết email có đăng ký hay không (BR-A06). Thành công thì pop về màn đăng nhập,
/// trả về email để điền sẵn.
class ForgotPasswordPage extends ConsumerStatefulWidget {
  const ForgotPasswordPage({super.key, this.initialEmail = ''});

  final String initialEmail;

  @override
  ConsumerState<ForgotPasswordPage> createState() => _ForgotPasswordPageState();
}

class _ForgotPasswordPageState extends ConsumerState<ForgotPasswordPage> {
  static const sentMessage =
      'Nếu email đã đăng ký, mã gồm 6 chữ số đã được gửi tới hộp thư.';

  final _formKey = GlobalKey<FormState>();
  late final _email = TextEditingController(text: widget.initialEmail);
  bool _busy = false;
  bool _sent = false;
  String? _error;

  @override
  void dispose() {
    _email.dispose();
    super.dispose();
  }

  Future<void> _send() async {
    FocusScope.of(context).unfocus();
    if (_busy || !_formKey.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _error = null;
      _sent = false;
    });
    final email = _email.text.trim();
    try {
      final challenge = await ref.read(authApiProvider).forgotPassword(email);
      if (!mounted) return;
      setState(() {
        _busy = false;
        _sent = true;
      });
      if (challenge == null) return;
      final proof = await Navigator.of(context).push<String>(
        MaterialPageRoute(builder: (_) => OtpPage(challenge: challenge)),
      );
      if (proof == null || !mounted) return;
      final done = await Navigator.of(context).push<bool>(
        MaterialPageRoute(builder: (_) => ResetPasswordPage(resetProof: proof)),
      );
      if (done == true && mounted) Navigator.of(context).pop(email);
    } on ApiException catch (e) {
      _fail(e.fieldErrors['email'] ?? authErrorMessage(e));
    } on NetworkException catch (e) {
      _fail(e.toString());
    }
  }

  void _fail(String message) {
    if (!mounted) return;
    setState(() {
      _busy = false;
      _error = message;
    });
  }

  @override
  Widget build(BuildContext context) {
    return Scaffold(
      body: GestureDetector(
        behavior: HitTestBehavior.translucent,
        onTap: () => FocusScope.of(context).unfocus(),
        child: SingleChildScrollView(
          child: Column(
            crossAxisAlignment: CrossAxisAlignment.stretch,
            children: [
              const AuthGymHeader(
                compact: true,
                showBackButton: true,
                badgeText: 'BƯỚC 1/3 • XÁC THỰC EMAIL',
                icon: Icons.lock_reset_rounded,
                title: 'Khôi phục mật khẩu',
                subtitle:
                    'Nhập email tài khoản VieGym để nhận mã xác thực gồm 6 chữ số.',
              ),
              SafeArea(
                top: false,
                child: Padding(
                  padding: const EdgeInsets.fromLTRB(24, 24, 24, 24),
                  child: Column(
                    crossAxisAlignment: CrossAxisAlignment.stretch,
                    children: [
                      Form(
                        key: _formKey,
                        child: TextFormField(
                          key: const Key('forgot-email'),
                          controller: _email,
                          enabled: !_busy,
                          keyboardType: TextInputType.emailAddress,
                          textInputAction: TextInputAction.done,
                          autofillHints: const [AutofillHints.email],
                          decoration: authInputDecoration(
                            context,
                            labelText: 'Email đã đăng ký',
                            hintText: 'you@example.com',
                            prefixIcon: Icons.email_outlined,
                          ),
                          validator: (v) => (v == null || v.trim().isEmpty)
                              ? 'Vui lòng nhập email'
                              : null,
                          onFieldSubmitted: (_) => _send(),
                        ),
                      ),
                      const SizedBox(height: 14),
                      if (_sent) ...[
                        const AuthNoticeBanner(
                          message: sentMessage,
                          isError: false,
                          textKey: Key('forgot-sent'),
                        ),
                        const SizedBox(height: 14),
                      ],
                      AuthPrimaryButton(
                        buttonKey: const Key('forgot-send'),
                        label: 'Gửi mã xác thực',
                        icon: Icons.send_rounded,
                        busy: _busy,
                        onPressed: _send,
                      ),
                      if (_error != null) ...[
                        const SizedBox(height: 14),
                        AuthNoticeBanner(
                          message: _error!,
                          textKey: const Key('forgot-error'),
                        ),
                      ],
                    ],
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
