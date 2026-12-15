/// docs/54 §3: Notification, trang danh sách, tùy chọn nhắc.
enum NotificationType {
  workoutReminder('WORKOUT_REMINDER'),
  hydration('HYDRATION'),
  progress('PROGRESS'),
  system('SYSTEM');

  const NotificationType(this.code);

  final String code;

  static NotificationType parse(Object? code) => values.firstWhere(
    (t) => t.code == code,
    orElse: () => NotificationType.system,
  );
}

class AppNotification {
  const AppNotification({
    required this.id,
    required this.type,
    required this.title,
    required this.content,
    required this.status,
    required this.createdAt,
    this.scheduledAt,
    this.sentAt,
    this.readAt,
    this.payload = const {},
  });

  factory AppNotification.fromJson(Map<String, dynamic> json) {
    DateTime? time(Object? v) =>
        v == null ? null : DateTime.parse(v as String).toLocal();
    final payload = json['payload'];
    return AppNotification(
      id: '${json['id']}',
      type: NotificationType.parse(json['type']),
      title: json['title'] as String? ?? '',
      content: json['content'] as String? ?? '',
      status: json['status'] as String? ?? 'SENT',
      scheduledAt: time(json['scheduledAt']),
      sentAt: time(json['sentAt']),
      readAt: time(json['readAt']),
      payload: payload is Map<String, dynamic> ? payload : const {},
      createdAt: time(json['createdAt']) ?? DateTime.now(),
    );
  }

  final String id;
  final NotificationType type;
  final String title;
  final String content;

  /// SCHEDULED | SENT | READ | CANCELLED | FAILED.
  final String status;
  final DateTime? scheduledAt;
  final DateTime? sentAt;
  final DateTime? readAt;
  final Map<String, dynamic> payload;
  final DateTime createdAt;

  bool get isRead => readAt != null || status == 'READ';

  /// Deep link do server gắn (vd. `/workout/schedule/{id}`); null nếu không có.
  String? get route => payload['route'] as String?;

  AppNotification markRead(DateTime at) => AppNotification(
    id: id,
    type: type,
    title: title,
    content: content,
    status: 'READ',
    scheduledAt: scheduledAt,
    sentAt: sentAt,
    readAt: readAt ?? at,
    payload: payload,
    createdAt: createdAt,
  );
}

class NotificationPage {
  const NotificationPage({
    required this.items,
    required this.page,
    required this.unreadCount,
  });

  factory NotificationPage.fromJson(Map<String, dynamic> json) =>
      NotificationPage(
        items: [
          for (final e in (json['items'] as List? ?? const []))
            AppNotification.fromJson(e as Map<String, dynamic>),
        ],
        page: (json['page'] as num?)?.toInt() ?? 0,
        unreadCount: (json['unreadCount'] as num?)?.toInt() ?? 0,
      );

  final List<AppNotification> items;
  final int page;
  final int unreadCount;
}

/// "22:00:00" hoặc "22:00" → "22:00".
String _hhmm(Object? v, String fallback) {
  final s = v as String?;
  return s == null || s.length < 5 ? fallback : s.substring(0, 5);
}

class NotificationPrefs {
  const NotificationPrefs({
    this.workoutEnabled = true,
    this.mealEnabled = true,
    this.weightEnabled = false,
    this.recommendationEnabled = true,
    this.weeklyReviewEnabled = false,
    this.quietHoursStart = '22:00',
    this.quietHoursEnd = '07:00',
    this.timezone = 'Asia/Ho_Chi_Minh',
  });

  factory NotificationPrefs.fromJson(Map<String, dynamic> json) =>
      NotificationPrefs(
        workoutEnabled: json['workoutEnabled'] as bool? ?? true,
        mealEnabled: json['mealEnabled'] as bool? ?? true,
        weightEnabled: json['weightEnabled'] as bool? ?? false,
        recommendationEnabled: json['recommendationEnabled'] as bool? ?? true,
        weeklyReviewEnabled: json['weeklyReviewEnabled'] as bool? ?? false,
        quietHoursStart: _hhmm(json['quietHoursStart'], '22:00'),
        quietHoursEnd: _hhmm(json['quietHoursEnd'], '07:00'),
        timezone: json['timezone'] as String? ?? 'Asia/Ho_Chi_Minh',
      );

  final bool workoutEnabled;
  final bool mealEnabled;
  final bool weightEnabled;
  final bool recommendationEnabled;
  final bool weeklyReviewEnabled;
  final String quietHoursStart;
  final String quietHoursEnd;
  final String timezone;

  NotificationPrefs copyWith({
    bool? workoutEnabled,
    bool? mealEnabled,
    bool? weightEnabled,
    bool? recommendationEnabled,
    bool? weeklyReviewEnabled,
    String? quietHoursStart,
    String? quietHoursEnd,
  }) => NotificationPrefs(
    workoutEnabled: workoutEnabled ?? this.workoutEnabled,
    mealEnabled: mealEnabled ?? this.mealEnabled,
    weightEnabled: weightEnabled ?? this.weightEnabled,
    recommendationEnabled: recommendationEnabled ?? this.recommendationEnabled,
    weeklyReviewEnabled: weeklyReviewEnabled ?? this.weeklyReviewEnabled,
    quietHoursStart: quietHoursStart ?? this.quietHoursStart,
    quietHoursEnd: quietHoursEnd ?? this.quietHoursEnd,
    timezone: timezone,
  );

  Map<String, dynamic> toJson() => {
    'workoutEnabled': workoutEnabled,
    'mealEnabled': mealEnabled,
    'weightEnabled': weightEnabled,
    'recommendationEnabled': recommendationEnabled,
    'weeklyReviewEnabled': weeklyReviewEnabled,
    'quietHoursStart': quietHoursStart,
    'quietHoursEnd': quietHoursEnd,
    'timezone': timezone,
  };
}
