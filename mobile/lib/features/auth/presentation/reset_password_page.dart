import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_client.dart';
import '../data/auth_api.dart';
import 'auth_errors.dart';
import 'auth_widgets.dart';
import 'password_rules.dart';

/// Bước cuối quên mật khẩu: đặt mật khẩu mới bằng `resetProof`. Thành công pop `true`.
class ResetPasswordPage extends ConsumerStatefulWidget {
  const ResetPasswordPage({super.key, required this.resetProof});

  final String resetProof;

  @override
  ConsumerState<ResetPasswordPage> createState() => _ResetPasswordPageState();
}

class _ResetPasswordPageState extends ConsumerState<ResetPasswordPage> {
  final _formKey = GlobalKey<FormState>();
  final _password = TextEditingController();
  final _confirm = TextEditingController();
  bool _obscurePassword = true;
  bool _obscureConfirm = true;
  bool _busy = false;
  String? _error;
  Map<String, String> _fieldErrors = const {};

  @override
  void dispose() {
    _password.dispose();
    _confirm.dispose();
    super.dispose();
  }

  Future<void> _submit() async {
    FocusScope.of(context).unfocus();
    setState(() => _fieldErrors = const {});
    if (_busy || !_formKey.currentState!.validate()) return;
    setState(() {
      _busy = true;
      _error = null;
    });
    try {
      await ref.read(authApiProvider).resetPassword(
            resetProof: widget.resetProof,
            newPassword: _password.text,
          );
      if (mounted) Navigator.of(context).pop(true);
    } catch (e) {
      if (!mounted) return;
      final fields = e is ApiException ? e.fieldErrors : const <String, String>{};
      setState(() {
        _busy = false;
        _fieldErrors = fields;
        _error = fields.isEmpty ? authErrorMessage(e) : null;
      });
      _formKey.currentState!.validate();
    }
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
                badgeText: 'KHÔI PHỤC MẬT KHẨU',
                icon: Icons.lock_reset_rounded,
                title: 'Đặt mật khẩu mới',
                subtitle: 'Mã xác thực đã đúng. Hãy chọn mật khẩu mới cho tài khoản.',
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
                        if (_error != null) ...[
                          AuthNoticeBanner(
                              message: _error!,
                              textKey: const Key('reset-error')),
                          const SizedBox(height: 14),
                        ],
                        TextFormField(
                          key: const Key('reset-password'),
                          controller: _password,
                          enabled: !_busy,
                          obscureText: _obscurePassword,
                          textInputAction: TextInputAction.next,
                          autofillHints: const [AutofillHints.newPassword],
                          decoration: authInputDecoration(
                            context,
                            labelText: 'Mật khẩu mới',
                            prefixIcon: Icons.lock_outline_rounded,
                            suffixIcon: PasswordVisibilityButton(
                              obscured: _obscurePassword,
                              onToggle: () => setState(
                                  () => _obscurePassword = !_obscurePassword),
                            ),
                          ),
                          validator: (v) =>
                              passwordRuleError(v) ?? _fieldErrors['newPassword'],
                        ),
                        PasswordChecklist(controller: _password, compact: true),
                        const SizedBox(height: 12),
                        TextFormField(
                          key: const Key('reset-confirm'),
                          controller: _confirm,
                          enabled: !_busy,
                          obscureText: _obscureConfirm,
                          textInputAction: TextInputAction.done,
                          decoration: authInputDecoration(
                            context,
                            labelText: 'Nhập lại mật khẩu mới',
                            prefixIcon: Icons.verified_user_outlined,
                            suffixIcon: PasswordVisibilityButton(
                              obscured: _obscureConfirm,
                              onToggle: () => setState(
                                  () => _obscureConfirm = !_obscureConfirm),
                            ),
                          ),
                          validator: (v) => v == _password.text
                              ? null
                              : 'Mật khẩu nhập lại không khớp',
                          onFieldSubmitted: (_) => _submit(),
                        ),
                        const SizedBox(height: 16),
                        AuthPrimaryButton(
                          buttonKey: const Key('reset-submit'),
                          label: 'Đặt lại mật khẩu',
                          icon: Icons.check_circle_outline_rounded,
                          busy: _busy,
                          onPressed: _submit,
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
