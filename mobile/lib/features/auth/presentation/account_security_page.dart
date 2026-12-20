import 'package:flutter/material.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../../../core/network/api_client.dart';
import '../../../core/network/error_text.dart';
import '../../../core/ui/gym_ui.dart';
import '../application/auth_controller.dart';
import '../data/auth_repository.dart';
import 'auth_widgets.dart';
import 'password_rules.dart';

/// Cài đặt → Bảo mật tài khoản: đổi mật khẩu (tài khoản LOCAL), trạng thái 2FA chỉ đọc.
class AccountSecurityPage extends ConsumerStatefulWidget {
  const AccountSecurityPage({super.key});

  @override
  ConsumerState<AccountSecurityPage> createState() =>
      _AccountSecurityPageState();
}

class _AccountSecurityPageState extends ConsumerState<AccountSecurityPage> {
  final _formKey = GlobalKey<FormState>();
  final _current = TextEditingController();
  final _password = TextEditingController();
  final _confirm = TextEditingController();
  bool _obscureCurrent = true;
  bool _obscureNew = true;
  bool _obscureConfirm = true;
  bool _busy = false;
  String? _error;
  String? _success;
  Map<String, String> _fieldErrors = const {};

  @override
  void dispose() {
    _current.dispose();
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
      _success = null;
    });
    try {
      await ref
          .read(authRepositoryProvider)
          .changePassword(_current.text, _password.text);
      if (!mounted) return;
      _current.clear();
      _password.clear();
      _confirm.clear();
      setState(() {
        _busy = false;
        _success = 'Đã đổi mật khẩu.';
      });
    } on ApiException catch (e) {
      _fail(e.fieldErrors.isEmpty ? e.message : null, e.fieldErrors);
    } catch (e) {
      _fail(friendlyError(e), const {});
    }
  }

  void _fail(String? message, Map<String, String> fieldErrors) {
    if (!mounted) return;
    setState(() {
      _busy = false;
      _error = message;
      _fieldErrors = fieldErrors;
    });
    _formKey.currentState!.validate();
  }

  Widget _passwordField({
    required Key key,
    required TextEditingController controller,
    required String label,
    required bool obscured,
    required VoidCallback onToggle,
    required FormFieldValidator<String> validator,
    TextInputAction action = TextInputAction.next,
    IconData icon = Icons.lock_outline_rounded,
  }) =>
      TextFormField(
        key: key,
        controller: controller,
        enabled: !_busy,
        obscureText: obscured,
        textInputAction: action,
        decoration: authInputDecoration(
          context,
          labelText: label,
          prefixIcon: icon,
          suffixIcon:
              PasswordVisibilityButton(obscured: obscured, onToggle: onToggle),
        ),
        validator: validator,
      );

  static String _providerLabel(String provider) => switch (provider) {
    'LOCAL' => 'Email và mật khẩu',
    'GOOGLE' => 'Google',
    'FACEBOOK' => 'Facebook',
    _ => provider,
  };

  @override
  Widget build(BuildContext context) {
    final auth = ref.watch(authControllerProvider).value;
    final provider = auth is Authenticated ? auth.user.authProvider : 'LOCAL';
    final canChange = provider == 'LOCAL';
    return GymScaffold(
      appBar: const GymAppBar(
        eyebrow: 'CÀI ĐẶT',
        title: 'Bảo mật tài khoản',
      ),
      body: ListView(
        padding: const EdgeInsets.fromLTRB(16, 16, 16, 32),
        children: [
          GymCard(
            padding: const EdgeInsets.all(18),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                const GymSectionHeader(
                  icon: Icons.shield_outlined,
                  title: 'Phương thức đăng nhập',
                ),
                const SizedBox(height: 8),
                ListTile(
                  key: const Key('security-provider'),
                  contentPadding: EdgeInsets.zero,
                  leading: const Icon(Icons.login_rounded),
                  title: const Text('Đăng nhập bằng'),
                  trailing: ConstrainedBox(
                    constraints: const BoxConstraints(maxWidth: 180),
                    child: Text(
                      _providerLabel(provider),
                      key: const Key('security-provider-value'),
                      textAlign: TextAlign.end,
                      style: const TextStyle(fontWeight: FontWeight.w700),
                    ),
                  ),
                ),
                const ListTile(
                  key: Key('security-2fa'),
                  contentPadding: EdgeInsets.zero,
                  leading: Icon(Icons.phonelink_lock_outlined),
                  title: Text('Xác thực 2 lớp'),
                  trailing: Text(
                    'Chưa hỗ trợ',
                    style: TextStyle(fontWeight: FontWeight.w700),
                  ),
                ),
              ],
            ),
          ),
          const SizedBox(height: 14),
          GymCard(
            padding: const EdgeInsets.all(18),
            child: !canChange
                ? const Text(
                    'Tài khoản đăng nhập bằng mạng xã hội không có mật khẩu để đổi.',
                    key: Key('security-no-password'),
                  )
                : Form(
                    key: _formKey,
                    child: Column(
                      crossAxisAlignment: CrossAxisAlignment.stretch,
                      children: [
                        const GymSectionHeader(
                          icon: Icons.lock_reset_rounded,
                          title: 'Đổi mật khẩu',
                        ),
                        const SizedBox(height: 12),
                        if (_error != null) ...[
                          AuthNoticeBanner(
                              message: _error!,
                              textKey: const Key('change-error')),
                          const SizedBox(height: 12),
                        ],
                        if (_success != null) ...[
                          AuthNoticeBanner(
                              message: _success!,
                              isError: false,
                              textKey: const Key('change-success')),
                          const SizedBox(height: 12),
                        ],
                        _passwordField(
                          key: const Key('change-current'),
                          controller: _current,
                          label: 'Mật khẩu hiện tại',
                          obscured: _obscureCurrent,
                          onToggle: () => setState(
                              () => _obscureCurrent = !_obscureCurrent),
                          validator: (v) => (v == null || v.isEmpty)
                              ? 'Vui lòng nhập mật khẩu hiện tại'
                              : _fieldErrors['currentPassword'],
                        ),
                        const SizedBox(height: 12),
                        _passwordField(
                          key: const Key('change-new'),
                          controller: _password,
                          label: 'Mật khẩu mới',
                          obscured: _obscureNew,
                          onToggle: () =>
                              setState(() => _obscureNew = !_obscureNew),
                          validator: (v) =>
                              passwordRuleError(v) ??
                              _fieldErrors['newPassword'],
                        ),
                        PasswordChecklist(controller: _password, compact: true),
                        const SizedBox(height: 12),
                        _passwordField(
                          key: const Key('change-confirm'),
                          controller: _confirm,
                          label: 'Nhập lại mật khẩu mới',
                          obscured: _obscureConfirm,
                          onToggle: () => setState(
                              () => _obscureConfirm = !_obscureConfirm),
                          icon: Icons.verified_user_outlined,
                          action: TextInputAction.done,
                          validator: (v) => v == _password.text
                              ? null
                              : 'Mật khẩu nhập lại không khớp',
                        ),
                        const SizedBox(height: 16),
                        AuthPrimaryButton(
                          buttonKey: const Key('change-submit'),
                          label: 'Đổi mật khẩu',
                          icon: Icons.check_circle_outline_rounded,
                          busy: _busy,
                          onPressed: _submit,
                        ),
                      ],
                    ),
                  ),
          ),
        ],
      ),
    );
  }
}
