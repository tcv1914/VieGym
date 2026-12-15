import 'dart:math';

/// UUID v4 cho `clientRequestId`: sinh một lần cho mỗi câu hỏi, giữ nguyên khi thử lại (BR-AI06).
String newRequestId([Random? random]) {
  final r = random ?? Random.secure();
  final b = List<int>.generate(16, (_) => r.nextInt(256));
  b[6] = (b[6] & 0x0f) | 0x40;
  b[8] = (b[8] & 0x3f) | 0x80;
  final hex = b.map((v) => v.toRadixString(16).padLeft(2, '0')).join();
  return '${hex.substring(0, 8)}-${hex.substring(8, 12)}-${hex.substring(12, 16)}-'
      '${hex.substring(16, 20)}-${hex.substring(20)}';
}

enum ChatRole { user, assistant }

enum RequestStatus { processing, succeeded, failed }

RequestStatus? _status(Object? code) => switch (code) {
  'PROCESSING' => RequestStatus.processing,
  'SUCCEEDED' => RequestStatus.succeeded,
  'FAILED' => RequestStatus.failed,
  _ => null,
};

class AiConversation {
  const AiConversation({
    required this.id,
    required this.title,
    required this.lastMessageAt,
    this.requestedMode,
  });

  factory AiConversation.fromJson(Map<String, dynamic> json) => AiConversation(
    id: '${json['id']}',
    title: json['title'] as String? ?? '',
    lastMessageAt: json['lastMessageAt'] == null
        ? DateTime.now()
        : DateTime.parse(json['lastMessageAt'] as String).toLocal(),
    requestedMode: json['requestedMode'] as String?,
  );

  final String id;
  final String title;
  final DateTime lastMessageAt;

  /// PERSONALIZED | GENERAL_KNOWLEDGE (server có thể hạ về GENERAL_KNOWLEDGE khi consent tắt).
  final String? requestedMode;
}

/// Tin nhắn đã lưu trên server. [requestStatus]/[clientRequestId] chỉ có ở tin của người dùng.
class ChatMessage {
  const ChatMessage({
    required this.id,
    required this.role,
    required this.content,
    required this.createdAt,
    this.requestStatus,
    this.clientRequestId,
    this.errorCode,
  });

  factory ChatMessage.fromJson(Map<String, dynamic> json) => ChatMessage(
    id: '${json['id']}',
    role: json['role'] == 'ASSISTANT' ? ChatRole.assistant : ChatRole.user,
    content: json['content'] as String,
    createdAt: json['createdAt'] == null
        ? DateTime.now()
        : DateTime.parse(json['createdAt'] as String).toLocal(),
    requestStatus: _status(json['requestStatus']),
    clientRequestId: json['clientRequestId'] as String?,
    errorCode: json['errorCode'] as String?,
  );

  final String id;
  final ChatRole role;
  final String content;
  final DateTime createdAt;
  final RequestStatus? requestStatus;
  final String? clientRequestId;
  final String? errorCode;

  bool get isFailedQuestion =>
      role == ChatRole.user && requestStatus == RequestStatus.failed;
}

/// Kết quả `POST /ai/conversations/{id}/messages` (API_specs §6): [mode] là chế độ thực tế của
/// câu trả lời theo consent tại thời điểm gửi.
class ChatResult {
  const ChatResult({
    required this.conversationId,
    required this.userMessage,
    this.assistantMessage,
    this.mode,
    this.correlationId,
  });

  factory ChatResult.fromJson(
    Map<String, dynamic> json, {
    required String conversationId,
    String? clientRequestId,
  }) {
    final answer = json['assistantMessage'] as Map<String, dynamic>?;
    return ChatResult(
      conversationId: conversationId,
      userMessage: ChatMessage.fromJson({
        ...(json['userMessage'] as Map<String, dynamic>),
        'requestStatus': 'SUCCEEDED',
        'clientRequestId': clientRequestId,
      }),
      assistantMessage: answer == null ? null : ChatMessage.fromJson(answer),
      mode: json['mode'] as String?,
      correlationId: json['correlationId'] as String?,
    );
  }

  final String conversationId;
  final ChatMessage userMessage;
  final ChatMessage? assistantMessage;

  /// PERSONALIZED | GENERAL_KNOWLEDGE.
  final String? mode;
  final String? correlationId;
}

const modePersonalized = 'PERSONALIZED';
const modeGeneral = 'GENERAL_KNOWLEDGE';
