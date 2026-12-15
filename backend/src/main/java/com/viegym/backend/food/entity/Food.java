package com.viegym.backend.food.entity;

import com.viegym.backend.exercise.SearchText;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/**
 * Một món với dinh dưỡng của đúng một khẩu phần chuẩn (BR-N01). Cột theo database.md §7.1 (docs/49 §11);
 * {@code code}, {@code category} (FK), {@code region}, {@code revision}, {@code imageUrl} là cột cũ giữ tạm.
 * API hiện tại vẫn thấy {@code servingSize}/{@code servingUnit} = null khi khẩu phần không đo bằng g/ml.
 */
@Entity
@Table(name = "foods")
public class Food {
    /** Đơn vị khẩu phần mặc định khi nguồn chỉ công bố "1 phần". */
    public static final String DEFAULT_SERVING_UNIT = "phần";

    @Id
    private UUID id;

    @Column(nullable = false, updatable = false, length = 30)
    private String code;

    @Column(nullable = false, length = 180)
    private String name;

    @Column(name = "name_en", length = 200)
    private String nameEn;

    @Column(name = "search_name", nullable = false, length = 180)
    private String nameSearch;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "category_id", nullable = false)
    private FoodCategory category;

    /** Tên nhóm món hiển thị (database.md §7.1), đồng bộ với {@code category.name}. */
    @Column(name = "category", nullable = false, length = 100)
    private String categoryName;

    @Enumerated(EnumType.STRING)
    @Column(length = 3)
    private FoodRegion region;

    @Column(name = "serving_amount", nullable = false, precision = 8, scale = 2)
    private BigDecimal servingAmount;

    @Column(name = "serving_unit", nullable = false, length = 30)
    private String servingUnitValue;

    @Column(name = "serving_description", nullable = false, length = 100)
    private String servingDescription;

    @Column(name = "calories_per_serving", nullable = false, precision = 8, scale = 2)
    private BigDecimal kcalPerServing;

    @Column(name = "protein_g_per_serving", nullable = false, precision = 7, scale = 2)
    private BigDecimal proteinPerServing;

    @Column(name = "carbs_g_per_serving", nullable = false, precision = 7, scale = 2)
    private BigDecimal carbsPerServing;

    @Column(name = "fat_g_per_serving", nullable = false, precision = 7, scale = 2)
    private BigDecimal fatPerServing;

    @Enumerated(EnumType.STRING)
    @Column(name = "data_quality", nullable = false, length = 10)
    private DataQuality dataQuality;

    @Column(nullable = false, length = 200)
    private String source;

    @Column(name = "source_url", length = 500)
    private String sourceUrl;

    @Column(name = "image_url", length = 500)
    private String imageUrl;

    @Column(name = "review_note", length = 300)
    private String reviewNote;

    @Column(name = "is_active", nullable = false)
    private boolean active;

    @Column(nullable = false, length = 200)
    private String slug;

    @Column(name = "grams_per_serving", precision = 8, scale = 2)
    private BigDecimal gramsPerServing;

    @Column(name = "is_estimated", nullable = false)
    private boolean estimated = true;

    @Column(name = "data_source", length = 255)
    private String dataSource;

    @Column(name = "source_note", columnDefinition = "text")
    private String sourceNote;

    /** PUBLIC/HIDDEN, luôn khớp {@code active}. */
    @Column(nullable = false, length = 20)
    private String visibility = "PUBLIC";

    @Column(name = "deleted_at", insertable = false)
    private Instant deletedAt;

    @Column(nullable = false)
    private int revision;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Food() {
    }

    /** Món admin tạo; {@code code} cố định từ lúc tạo (docs/31 §3), slug do admin đặt hoặc sinh từ tên. */
    public Food(String code, FoodValues values, Instant now) {
        this.id = UUID.randomUUID();
        this.code = code;
        this.revision = 1;
        this.updatedAt = now;
        assign(values);
    }

    /** Ghi đè toàn bộ trường sửa được và tăng revision; snapshot thực đơn cũ không bị đụng (NUT-BR05). */
    public void update(FoodValues values, Instant now) {
        assign(values);
        this.revision++;
        this.updatedAt = now;
    }

    /** Xóa mềm: ẩn khỏi người dùng, giữ dòng cho snapshot/thực đơn cũ. */
    public void softDelete(Instant now) {
        this.deletedAt = now;
        this.visibility = "HIDDEN";
        this.active = false;
        this.revision++;
        this.updatedAt = now;
    }

    public FoodValues values() {
        return new FoodValues(name, nameEn, slug, category, servingAmount, servingUnitValue, gramsPerServing,
            kcalPerServing, proteinPerServing, carbsPerServing, fatPerServing, dataSource, sourceNote, estimated,
            visibility);
    }

    private void assign(FoodValues v) {
        this.name = v.name();
        this.nameEn = v.nameEn();
        this.nameSearch = SearchText.fit(SearchText.normalize(v.name()), SearchText.MAX_LENGTH);
        this.slug = v.slug();
        this.category = v.category();
        this.categoryName = v.category().getName();
        // Nhãn khẩu phần chỉ sinh lại khi lượng/đơn vị đổi, để không ghi đè nhãn dataset ("1 chén (200g)").
        boolean servingChanged = servingDescription == null || servingAmount == null
            || servingAmount.compareTo(v.servingAmount()) != 0 || !v.servingUnit().equals(servingUnitValue);
        this.servingAmount = v.servingAmount();
        this.servingUnitValue = v.servingUnit();
        if (servingChanged) {
            this.servingDescription = v.servingAmount().stripTrailingZeros().toPlainString() + " " + v.servingUnit();
        }
        this.gramsPerServing = v.gramsPerServing();
        this.kcalPerServing = v.kcalPerServing();
        this.proteinPerServing = v.proteinPerServing();
        this.carbsPerServing = v.carbsPerServing();
        this.fatPerServing = v.fatPerServing();
        this.estimated = v.estimated();
        // Cột cũ data_quality/source (NOT NULL) suy từ estimated/dataSource.
        this.dataQuality = v.estimated() ? DataQuality.ESTIMATED : DataQuality.SOURCED;
        this.dataSource = v.dataSource();
        this.sourceNote = v.sourceNote();
        this.source = v.dataSource() == null ? (source != null ? source : "Admin")
            : v.dataSource().length() > 200 ? v.dataSource().substring(0, 200) : v.dataSource();
        this.visibility = v.visibility();
        this.active = "PUBLIC".equals(v.visibility());
    }

    private boolean measured() {
        return "g".equals(servingUnitValue) || "ml".equals(servingUnitValue);
    }

    public UUID getId() {
        return id;
    }

    public String getCode() {
        return code;
    }

    public String getName() {
        return name;
    }

    public String getNameEn() {
        return nameEn;
    }

    public FoodCategory getCategory() {
        return category;
    }

    public String getCategoryName() {
        return categoryName;
    }

    public FoodRegion getRegion() {
        return region;
    }

    /** Khối lượng/thể tích khẩu phần (g/ml) cho API cũ; null khi khẩu phần là "1 phần" (docs/20 §2). */
    public BigDecimal getServingSize() {
        return measured() ? servingAmount : null;
    }

    public String getServingUnit() {
        return measured() ? servingUnitValue : null;
    }

    public BigDecimal getServingAmount() {
        return servingAmount;
    }

    public String getServingUnitValue() {
        return servingUnitValue;
    }

    public String getServingDescription() {
        return servingDescription;
    }

    public BigDecimal getKcalPerServing() {
        return kcalPerServing;
    }

    public BigDecimal getProteinPerServing() {
        return proteinPerServing;
    }

    public BigDecimal getCarbsPerServing() {
        return carbsPerServing;
    }

    public BigDecimal getFatPerServing() {
        return fatPerServing;
    }

    public DataQuality getDataQuality() {
        return dataQuality;
    }

    public String getSource() {
        return source;
    }

    public String getSourceUrl() {
        return sourceUrl;
    }

    public String getImageUrl() {
        return imageUrl;
    }

    public String getReviewNote() {
        return reviewNote;
    }

    public boolean isActive() {
        return active;
    }

    public boolean isDeleted() {
        return deletedAt != null;
    }

    public int getRevision() {
        return revision;
    }

    public String getSlug() {
        return slug;
    }

    public BigDecimal getGramsPerServing() {
        return gramsPerServing;
    }

    public String getDataSource() {
        return dataSource;
    }

    public String getSourceNote() {
        return sourceNote;
    }

    public String getVisibility() {
        return visibility;
    }

    /** Bài còn dùng được ở mọi nơi người dùng thấy: bật, PUBLIC và chưa xóa mềm (docs/50 §4). */
    public boolean isAvailable() {
        return active && "PUBLIC".equals(visibility) && deletedAt == null;
    }

    public boolean isEstimated() {
        return estimated;
    }
}
