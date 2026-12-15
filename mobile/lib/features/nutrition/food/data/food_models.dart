/// Món ăn theo contract docs/50 §4 / API_specs §5. Mọi số dinh dưỡng là của MỘT khẩu phần
/// [FoodSummary.serving]; không phải /100 g.
///
/// Parser nhận cả shape mới (`serving`, `nutritionPerServing`, `estimated`, `category` là
/// chuỗi) lẫn field cũ (`kcalPerServing`, `servingDescription`, `dataQuality`, `category`
/// là `{code,name}`) trong thời gian chuyển tiếp.
library;

import '../../../../core/ui/catalog_media.dart';

/// `GET /food-categories`: `{code, name}`.
class FoodCategory {
  const FoodCategory({required this.code, required this.name});

  factory FoodCategory.fromJson(Map<String, dynamic> json) =>
      FoodCategory(code: json['code'] as String, name: json['name'] as String);

  final String code;
  final String name;
}

double _num(Object? v) => v is num ? v.toDouble() : 0;
double? _numOrNull(Object? v) => v is num ? v.toDouble() : null;

/// `serving: {amount, unit, gramsPerServing}`.
class FoodServing {
  const FoodServing({
    this.amount = 1,
    this.unit = 'phần',
    this.gramsPerServing,
  });

  factory FoodServing.fromJson(Map<String, dynamic> json) => FoodServing(
    amount: _numOrNull(json['amount']) ?? 1,
    unit: (json['unit'] as String?)?.trim().isNotEmpty == true
        ? json['unit'] as String
        : 'phần',
    gramsPerServing: _numOrNull(json['gramsPerServing']),
  );

  final double amount;
  final String unit;

  /// Null khi nguồn không ghi khối lượng phần.
  final double? gramsPerServing;
}

class FoodSummary {
  const FoodSummary({
    required this.id,
    required this.name,
    required this.categoryName,
    this.categoryCode,
    this.serving,
    this.servingDescription,
    this.servingSize,
    this.servingUnit,
    required this.kcal,
    required this.protein,
    required this.carbs,
    required this.fat,
    this.estimated = false,
    this.favorite = false,
    this.code,
    this.regionName,
    this.imageUrl,
  });

  factory FoodSummary.fromJson(Map<String, dynamic> json) {
    final category = json['category'];
    final nutrition = json['nutritionPerServing'];
    final n = nutrition is Map<String, dynamic> ? nutrition : null;
    final servingJson = json['serving'];
    final region = json['region'];
    final quality = json['dataQuality'] as String?;
    return FoodSummary(
      id: json['id'] as String,
      name: json['name'] as String,
      categoryName: switch (category) {
        String s => s,
        Map<String, dynamic> m => m['name'] as String? ?? '',
        _ => '',
      },
      categoryCode: switch (category) {
        Map<String, dynamic> m => m['code'] as String?,
        _ => switch (json['legacyCategory']) {
          Map<String, dynamic> m => m['code'] as String?,
          _ => null,
        },
      },
      serving: servingJson is Map<String, dynamic>
          ? FoodServing.fromJson(servingJson)
          : null,
      servingDescription: json['servingDescription'] as String?,
      servingSize: _numOrNull(json['servingSize']),
      servingUnit: json['servingUnit'] as String?,
      kcal: _num(n?['caloriesKcal'] ?? json['kcalPerServing']),
      protein: _num(n?['proteinG'] ?? json['proteinPerServing']),
      carbs: _num(n?['carbsG'] ?? json['carbsPerServing']),
      fat: _num(n?['fatG'] ?? json['fatPerServing']),
      estimated:
          json['estimated'] as bool? ??
          (quality == 'ESTIMATED' || quality == 'DEMO'),
      favorite: json['favorite'] as bool? ?? false,
      code: json['code'] as String?,
      regionName: region is Map<String, dynamic>
          ? region['name'] as String?
          : null,
      imageUrl: json['imageUrl'] as String?,
    );
  }

  final String id;
  final String name;
  final String categoryName;
  final String? categoryCode;

  /// Null khi backend còn trả shape cũ.
  final FoodServing? serving;

  /// Deprecated: mô tả khẩu phần cũ (vd. "1 bát") và khối lượng phần; chỉ dùng khi
  /// chưa có [serving].
  final String? servingDescription;
  final double? servingSize;
  final String? servingUnit;

  /// Gam của 1 khẩu phần nếu biết (để nhập theo gam / hiển thị).
  double? get gramsPerServing =>
      serving?.gramsPerServing ?? (servingUnit == 'g' ? servingSize : null);
  final double kcal;
  final double protein;
  final double carbs;
  final double fat;

  /// `true` → UI ghi rõ "Giá trị tham khảo".
  final bool estimated;
  final bool favorite;

  /// Deprecated: mã nguồn, vùng đo, ảnh.
  final String? code;
  final String? regionName;
  final String? imageUrl;
}

class FoodDetail {
  const FoodDetail({
    this.media = const [],
    required this.summary,
    this.nameEn,
    this.dataSource,
    this.sourceNote,
    this.sourceUrl,
  });

  factory FoodDetail.fromJson(Map<String, dynamic> json) => FoodDetail(
    media: CatalogAsset.parse(json['media']),
    summary: FoodSummary.fromJson(json),
    nameEn: json['nameEn'] as String?,
    dataSource: json['dataSource'] as String? ?? json['source'] as String?,
    sourceNote: json['sourceNote'] as String?,
    sourceUrl: json['sourceUrl'] as String?,
  );

  final List<CatalogAsset> media;
  final FoodSummary summary;
  final String? nameEn;
  final String? dataSource;
  final String? sourceNote;
  final String? sourceUrl;
}

class FoodPage {
  const FoodPage({
    required this.items,
    required this.totalItems,
    required this.hasNext,
  });

  factory FoodPage.fromJson(Map<String, dynamic> json) => FoodPage(
    items: (json['content'] as List)
        .map((e) => FoodSummary.fromJson(e as Map<String, dynamic>))
        .toList(),
    totalItems: json['totalElements'] as int? ?? 0,
    hasNext: json['hasNext'] as bool? ?? false,
  );

  final List<FoodSummary> items;
  final int totalItems;
  final bool hasNext;
}

class FoodQuery {
  const FoodQuery({this.keyword = '', this.category});

  final String keyword;

  /// Mã nhóm từ `/food-categories`.
  final String? category;

  int get filterCount => category == null ? 0 : 1;

  bool get isEmpty => keyword.trim().isEmpty && filterCount == 0;

  FoodQuery withKeyword(String value) =>
      FoodQuery(keyword: value, category: category);

  FoodQuery withCategory(String? value) =>
      FoodQuery(keyword: keyword, category: value);

  Map<String, String> toQueryParameters({
    required int page,
    required int size,
  }) => {
    if (keyword.trim().isNotEmpty) 'q': keyword.trim(),
    'category': ?category,
    'page': '$page',
    'size': '$size',
  };

  @override
  bool operator ==(Object other) =>
      other is FoodQuery &&
      other.keyword.trim() == keyword.trim() &&
      other.category == category;

  @override
  int get hashCode => Object.hash(keyword.trim(), category);
}
