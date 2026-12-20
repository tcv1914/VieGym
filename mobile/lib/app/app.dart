import 'package:flutter/material.dart';
import 'package:flutter_localizations/flutter_localizations.dart';
import 'package:flutter_riverpod/flutter_riverpod.dart';

import '../core/theme/app_theme.dart';
import '../core/ui/gym_ui.dart';
import '../features/auth/application/auth_controller.dart';
import '../features/auth/presentation/login_page.dart';
import '../features/onboarding/presentation/onboarding_flow.dart';
import 'home_shell.dart';

class VieGymApp extends StatelessWidget {
  const VieGymApp({super.key});

  @override
  Widget build(BuildContext context) {
    return MaterialApp(
      title: 'VieGym',
      debugShowCheckedModeBanner: false,
      theme: AppTheme.light(),
      locale: const Locale('vi'),
      supportedLocales: const [Locale('vi'), Locale('en')],
      localizationsDelegates: const [
        GlobalMaterialLocalizations.delegate,
        GlobalWidgetsLocalizations.delegate,
        GlobalCupertinoLocalizations.delegate,
      ],
      home: const AuthGate(),
    );
  }
}

/// Chọn màn theo trạng thái phiên: khôi phục → đăng nhập / onboarding / các tab chính / lỗi mạng.
/// Chưa có hồ sơ sức khỏe → onboarding (docs/52 D5); giữ nguyên tới khi xong cả màn kết quả và
/// bước chọn thiết bị, dù cờ onboarding đã đổi ngay sau POST /health/profile.
class AuthGate extends ConsumerStatefulWidget {
  const AuthGate({super.key});

  @override
  ConsumerState<AuthGate> createState() => _AuthGateState();
}

class _AuthGateState extends ConsumerState<AuthGate> {
  bool _onboarding = false;

  @override
  Widget build(BuildContext context) {
    final auth = ref.watch(authControllerProvider);
    if (auth.isLoading) {
      return const GymScaffold(
        body: Center(child: CircularProgressIndicator()),
      );
    }
    final state = auth.value;
    if (state is Authenticated && !state.user.hasHealthProfile) {
      _onboarding = true;
    } else if (state is! Authenticated) {
      _onboarding = false;
    }
    return switch (state) {
      Authenticated() when _onboarding => OnboardingFlow(
        key: ValueKey(state.user.id),
        onFinished: () => setState(() => _onboarding = false),
      ),
      Authenticated() => const HomeShell(),
      Unauthenticated(:final message) => LoginPage(message: message),
      RestoreFailed(:final message) => _RestoreFailedPage(message: message),
      null => const GymScaffold(
        body: Center(child: CircularProgressIndicator()),
      ),
    };
  }
}

class _RestoreFailedPage extends ConsumerWidget {
  const _RestoreFailedPage({required this.message});

  final String message;

  @override
  Widget build(BuildContext context, WidgetRef ref) {
    return GymScaffold(
      body: GymStateView(
        icon: Icons.cloud_off_rounded,
        accent: Theme.of(context).colorScheme.error,
        message: message,
        action: FilledButton.icon(
          onPressed: () =>
              ref.read(authControllerProvider.notifier).retryRestore(),
          icon: const Icon(Icons.refresh_rounded, size: 18),
          label: const Text('Thử lại'),
        ),
      ),
    );
  }
}
