package com.viegym.backend.exercise;

import com.viegym.backend.catalog.ExerciseEquipmentLink;
import com.viegym.backend.catalog.ExerciseMuscleLink;
import com.viegym.backend.catalog.FavoriteExercise;
import com.viegym.backend.exercise.entity.Difficulty;
import com.viegym.backend.exercise.entity.Equipment;
import com.viegym.backend.exercise.entity.Exercise;
import com.viegym.backend.exercise.entity.MuscleGroup;
import jakarta.persistence.criteria.CriteriaBuilder;
import jakarta.persistence.criteria.CriteriaQuery;
import jakarta.persistence.criteria.Order;
import jakarta.persistence.criteria.Predicate;
import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;

final class ExerciseSpecifications {
    private ExerciseSpecifications() {
    }

    /** Bộ lọc của GET /exercises; trường null = không lọc. */
    record Filter(String normalizedQuery, UUID muscleGroupId, UUID equipmentId, Difficulty difficulty,
                  MuscleGroup legacyMuscleGroup, Equipment legacyEquipment, UUID favoriteOfUser) {
    }

    /** Điều kiện hiển thị cho người dùng: bật, PUBLIC, chưa xóa mềm; client không bỏ được. */
    private static Predicate visible(Root<Exercise> root, CriteriaBuilder cb) {
        return cb.and(cb.isTrue(root.get("active")), cb.equal(root.get("visibility"), "PUBLIC"),
            cb.isNull(root.get("deletedAt")));
    }

    /**
     * Danh sách lọc + sắp xếp. Sắp xếp đặt ngay trong spec (không dùng Pageable.sort) vì cần biểu thức CASE;
     * truy vấn đếm (kết quả Long) không sắp xếp.
     *
     * @param allowedEquipment tập thiết bị coi như có sẵn (đã gồm BODYWEIGHT)
     * @param compatibleOnly   true = chỉ bài mà mọi thiết bị bắt buộc nằm trong {@code allowedEquipment}
     * @param compatibleFirst  true = bài tương thích xếp trước
     * @param direction        null để ưu tiên ảnh, hoặc hướng sắp theo tên do người dùng chọn
     */
    static Specification<Exercise> listing(Filter f, Set<UUID> allowedEquipment, boolean compatibleOnly,
                                           boolean compatibleFirst, Sort.Direction direction) {
        return (root, query, cb) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(visible(root, cb));
            if (!f.normalizedQuery().isEmpty()) {
                String pattern = "%" + SearchText.escapeLike(f.normalizedQuery()) + "%";
                predicates.add(cb.like(root.get("nameSearch"), pattern, SearchText.LIKE_ESCAPE));
            }
            if (f.muscleGroupId() != null) {
                predicates.add(cb.exists(muscleLink(root, query, cb, Set.of(f.muscleGroupId()), false)));
            }
            if (f.equipmentId() != null) {
                predicates.add(cb.exists(equipmentLink(root, query, cb, f.equipmentId())));
            }
            if (f.difficulty() != null) {
                predicates.add(cb.equal(root.get("difficulty"), f.difficulty()));
            }
            if (f.legacyMuscleGroup() != null) {
                predicates.add(cb.equal(root.get("muscleGroup"), f.legacyMuscleGroup()));
            }
            if (f.legacyEquipment() != null) {
                predicates.add(cb.equal(root.get("equipment"), f.legacyEquipment()));
            }
            if (f.favoriteOfUser() != null) {
                predicates.add(cb.exists(favorite(root, query, cb, f.favoriteOfUser())));
            }
            if (compatibleOnly) {
                predicates.add(cb.not(cb.exists(missingRequired(root, query, cb, allowedEquipment))));
            }
            if (!isCount(query)) {
                List<Order> order = new ArrayList<>();
                if (direction == null) {
                    Subquery<Integer> images = query.subquery(Integer.class);
                    Root<ExerciseImage> image = images.from(ExerciseImage.class);
                    images.select(cb.literal(1)).where(cb.equal(image.get("ownerId"), root.get("id")));
                    Predicate hasImage = cb.or(cb.exists(images),
                        cb.notEqual(cb.trim(root.<String>get("thumbnailUrl")), ""));
                    order.add(cb.asc(cb.<Integer>selectCase().when(hasImage, 0).otherwise(1)));
                }
                if (compatibleFirst) {
                    order.add(cb.asc(incompatibleRank(root, query, cb, allowedEquipment)));
                }
                addNameOrder(order, root, cb, direction);
                query.orderBy(order);
            }
            return cb.and(predicates.toArray(Predicate[]::new));
        };
    }

    /**
     * Bài thay thế: PUBLIC, khác bài gốc, có chung ≥1 nhóm cơ chính. Thứ tự: tương thích thiết bị, cùng
     * movementPattern, tên.
     */
    static Specification<Exercise> alternatives(UUID sourceId, Set<UUID> primaryMuscleIds, String movementPattern,
                                                Set<UUID> allowedEquipment) {
        return (root, query, cb) -> {
            Predicate where = cb.and(visible(root, cb), cb.notEqual(root.get("id"), sourceId),
                cb.exists(muscleLink(root, query, cb, primaryMuscleIds, true)));
            if (!isCount(query)) {
                List<Order> order = new ArrayList<>();
                order.add(cb.asc(incompatibleRank(root, query, cb, allowedEquipment)));
                if (movementPattern != null) {
                    order.add(cb.asc(cb.<Integer>selectCase().when(cb.equal(root.get("movementPattern"),
                        movementPattern), 0).otherwise(1)));
                }
                addNameOrder(order, root, cb, Sort.Direction.ASC);
                query.orderBy(order);
            }
            return where;
        };
    }

    private static boolean isCount(CriteriaQuery<?> query) {
        return Long.class.equals(query.getResultType()) || long.class.equals(query.getResultType());
    }

    // search_name không duy nhất; thêm id để thứ tự ổn định giữa các trang.
    private static void addNameOrder(List<Order> order, Root<Exercise> root, CriteriaBuilder cb,
                                     Sort.Direction direction) {
        order.add(direction == Sort.Direction.DESC ? cb.desc(root.get("nameSearch")) : cb.asc(root.get("nameSearch")));
        order.add(cb.asc(root.get("id")));
    }

    /** 0 = tương thích, 1 = còn thiếu thiết bị bắt buộc. */
    private static jakarta.persistence.criteria.Expression<Integer> incompatibleRank(Root<Exercise> root,
            CriteriaQuery<?> query, CriteriaBuilder cb, Set<UUID> allowed) {
        return cb.<Integer>selectCase().when(cb.exists(missingRequired(root, query, cb, allowed)), 1).otherwise(0);
    }

    /** Có ít nhất một thiết bị bắt buộc ngoài tập đã có. */
    private static Subquery<Integer> missingRequired(Root<Exercise> root, CriteriaQuery<?> query, CriteriaBuilder cb,
                                                     Set<UUID> allowed) {
        Subquery<Integer> sq = query.subquery(Integer.class);
        Root<ExerciseEquipmentLink> link = sq.from(ExerciseEquipmentLink.class);
        List<Predicate> where = new ArrayList<>();
        where.add(cb.equal(link.get("id").get("exerciseId"), root.get("id")));
        where.add(cb.isTrue(link.get("required")));
        if (!allowed.isEmpty()) {
            where.add(cb.not(link.get("id").get("equipmentId").in(allowed)));
        }
        return sq.select(cb.literal(1)).where(where.toArray(Predicate[]::new));
    }

    private static Subquery<Integer> equipmentLink(Root<Exercise> root, CriteriaQuery<?> query, CriteriaBuilder cb,
                                                   UUID equipmentId) {
        Subquery<Integer> sq = query.subquery(Integer.class);
        Root<ExerciseEquipmentLink> link = sq.from(ExerciseEquipmentLink.class);
        return sq.select(cb.literal(1)).where(cb.equal(link.get("id").get("exerciseId"), root.get("id")),
            cb.equal(link.get("id").get("equipmentId"), equipmentId));
    }

    private static Subquery<Integer> muscleLink(Root<Exercise> root, CriteriaQuery<?> query, CriteriaBuilder cb,
                                                Set<UUID> muscleIds, boolean primaryOnly) {
        Subquery<Integer> sq = query.subquery(Integer.class);
        Root<ExerciseMuscleLink> link = sq.from(ExerciseMuscleLink.class);
        List<Predicate> where = new ArrayList<>();
        where.add(cb.equal(link.get("id").get("exerciseId"), root.get("id")));
        where.add(link.get("id").get("muscleGroupId").in(muscleIds));
        if (primaryOnly) {
            where.add(cb.equal(link.get("id").get("role"), ExerciseMuscleLink.PRIMARY));
        }
        return sq.select(cb.literal(1)).where(where.toArray(Predicate[]::new));
    }

    private static Subquery<Integer> favorite(Root<Exercise> root, CriteriaQuery<?> query, CriteriaBuilder cb,
                                              UUID userId) {
        Subquery<Integer> sq = query.subquery(Integer.class);
        Root<FavoriteExercise> fav = sq.from(FavoriteExercise.class);
        return sq.select(cb.literal(1)).where(cb.equal(fav.get("id").get("exerciseId"), root.get("id")),
            cb.equal(fav.get("id").get("userId"), userId));
    }
}
