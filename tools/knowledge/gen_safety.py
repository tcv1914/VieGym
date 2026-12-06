"""Generate knowledge/safety/joint_load.json and pain_rules.json (one-off helper, scratchpad)."""
import json
import sys
from pathlib import Path

OUT = Path(sys.argv[1])

NHS = {
    "back": "https://www.nhs.uk/conditions/back-pain/",
    "knee": "https://www.nhs.uk/conditions/knee-pain/",
    "shoulder": "https://www.nhs.uk/conditions/shoulder-pain/",
    "neck": "https://www.nhs.uk/conditions/neck-pain/",
    "hip": "https://www.nhs.uk/conditions/hip-pain/",
    "ankle": "https://www.nhs.uk/symptoms/foot-pain/ankle-pain/",
    "wrist": "https://www.nhs.uk/conditions/hand-pain/wrist-pain/",
    "elbow": "https://www.nhs.uk/symptoms/elbow-and-arm-pain/",
    "sprain": "https://www.nhs.uk/conditions/sprains-and-strains/",
    "chest": "https://www.nhs.uk/conditions/chest-pain/",
    "pregnancy": "https://www.nhs.uk/pregnancy/keeping-well/exercise/",
}
MEDLINE_LBP = "https://medlineplus.gov/ency/article/007425.htm"

META_COMMON = {
    "license": "Tự soạn (VieGym). Diễn giải, không chép nguyên văn; dấu hiệu cảnh báo đối chiếu NHS website (Open Government Licence v3.0) và MedlinePlus (bài bách khoa A.D.A.M. có bản quyền - chỉ diễn giải, ghi nguồn).",
    "retrieved_at": "2026-11-30",
    "evidence": "CURATED",
    "review_status": "DRAFT",
    "language": "vi",
}

H, M = "high", "moderate"
LOAD = {
    "horizontal_push": ([("shoulder", H), ("elbow", M), ("wrist", M)],
                        "Đẩy ngang (bench press, hít đất): vai chịu tải chính; khuỷu và cổ tay đỡ tạ."),
    "vertical_push": ([("shoulder", H), ("elbow", M), ("wrist", M), ("upper_back", M), ("lower_back", M)],
                      "Đẩy qua đầu: vai ở tư thế giơ cao; đứng đẩy thì lưng dưới dễ ưỡn bù."),
    "horizontal_pull": ([("upper_back", H), ("shoulder", M), ("elbow", M), ("lower_back", M)],
                        "Kéo ngang (row): lưng trên và bả vai làm chính; row cúi người tải lưng dưới."),
    "vertical_pull": ([("shoulder", H), ("elbow", M), ("wrist", M), ("upper_back", M)],
                      "Kéo xà, lat pulldown: vai ở tư thế giơ cao, khuỷu và cổ tay chịu lực kéo."),
    "squat": ([("knee", H), ("hip", H), ("lower_back", M), ("ankle", M)],
              "Squat: gối và hông gập sâu dưới tải; tạ đòn trên lưng làm tăng tải cột sống (và vai khi đặt đòn sau gáy)."),
    "hinge": ([("lower_back", H), ("hip", H), ("knee", M)],
              "Bản lề hông (deadlift, RDL, good morning): lưng dưới phải giữ thẳng dưới tải lớn."),
    "lunge": ([("knee", H), ("hip", H), ("ankle", M)],
              "Lunge/split squat: tải một chân, đòi hỏi thăng bằng; gối trước chịu tải lớn."),
    "carry": ([("wrist", M), ("elbow", M), ("shoulder", M), ("upper_back", M), ("lower_back", M),
               ("hip", M), ("knee", M), ("ankle", M)],
              "Mang vác (farmer walk): tải toàn thân vừa phải, tay cầm nặng tải cổ tay/khuỷu, thân phải giữ vững."),
    "core_flexion": ([("lower_back", M), ("neck", M), ("hip", M)],
                     "Gập bụng (crunch, sit-up): cột sống gập lặp lại; kéo tay sau gáy dễ gây căng cổ."),
    "core_anti_extension": ([("lower_back", M), ("shoulder", M), ("wrist", M)],
                            "Plank, ab rollout: giữ lưng không võng; chống tay tải vai/cổ tay."),
    "core_rotation": ([("lower_back", H), ("upper_back", M), ("hip", M), ("shoulder", M)],
                      "Xoay thân có tải (woodchop, Russian twist): xoắn cột sống - tránh khi đau lưng cấp."),
    "elbow_flexion": ([("elbow", H), ("wrist", M), ("shoulder", M)],
                      "Cuốn tay trước (curl): khuỷu chịu tải chính, cổ tay giữ tạ."),
    "elbow_extension": ([("elbow", H), ("shoulder", M), ("wrist", M)],
                        "Duỗi tay sau (pushdown, skull crusher, overhead extension): khuỷu chịu tải; bản qua đầu tải vai."),
    "shoulder_raise": ([("shoulder", H), ("upper_back", M), ("neck", M)],
                       "Nâng ngang/trước vai: tay đòn dài nên vai chịu tải lớn dù tạ nhẹ; dễ nhún cổ bù."),
    "shoulder_shrug": ([("neck", M), ("shoulder", M), ("upper_back", M)],
                       "Nhún vai: cơ cầu vai và vùng cổ chịu tải."),
    "calf_raise": ([("ankle", H), ("knee", M)],
                   "Nhón gót: cổ chân và gân gót chịu tải chính."),
    "knee_extension": ([("knee", H)],
                       "Đá đùi trên máy: tải tập trung ở khớp gối, đặc biệt ở đoạn gần duỗi thẳng."),
    "knee_flexion": ([("knee", H), ("hip", M)],
                     "Móc đùi (leg curl): gối chịu tải chính; nằm sấp dễ ưỡn hông bù."),
    "hip_abduction": ([("hip", H), ("lower_back", M)],
                      "Dạng hông (máy, dây kháng lực): khớp hông chịu tải; đứng dạng chân dễ nghiêng thân bù."),
    "hip_adduction": ([("hip", H), ("knee", M)],
                      "Khép hông: hông chịu tải; đệm đặt ở gối gây lực ở mặt trong gối."),
    "hip_extension_isolation": ([("hip", H), ("lower_back", M), ("knee", M)],
                                "Hip thrust, glute bridge, kickback: hông chịu tải; ưỡn quá mức ở đỉnh tải lưng dưới."),
    "wrist_forearm": ([("wrist", H), ("elbow", M)],
                      "Cuốn/duỗi cổ tay, bóp tay: cổ tay chịu tải chính, gân quanh khuỷu cũng làm việc."),
    "neck": ([("neck", H), ("upper_back", M)],
             "Bài cổ có tải (gập/ngửa cổ với tạ, đai đầu): tải trực tiếp lên cột sống cổ."),
    "cardio": ([("knee", M), ("ankle", M), ("hip", M)],
               "Cardio: tải tùy hình thức - chạy/nhảy dội lực lên gối, cổ chân, hông; xe đạp, bơi, đi bộ nhẹ hơn; máy chèo tải lưng dưới và vai."),
    "mobility": ([],
                 "Giãn cơ/di động khớp: tải thấp, nhưng vẫn chỉ tập trong phạm vi không đau; khớp chịu tác động là khớp đang được kéo giãn."),
}

# ---- pain rules: avoid (dict pattern->None), modify (pattern->how), safer list
RULES = {
    "shoulder": dict(
        avoid=["horizontal_push", "vertical_push", "vertical_pull", "shoulder_raise"],
        modify={
            "horizontal_pull": "Kéo ngang tạ nhẹ, tay sát thân, chỉ kéo trong tầm không đau; không kéo tay ra sau quá mức.",
            "carry": "Tạ nhẹ hơn, quãng ngắn; bỏ nếu vai đau khi cầm.",
            "core_anti_extension": "Đổi plank chống tay sang plank cẳng tay hoặc tựa tường; dừng nếu vai đau.",
            "core_rotation": "Bỏ biến thể dùng cáp/tạ cầm tay qua đầu; xoay nhẹ không tải.",
            "elbow_flexion": "Tạ nhẹ, khuỷu sát thân, không đưa khuỷu ra trước hay lên cao.",
            "elbow_extension": "Chỉ làm biến thể tay để thấp (pushdown dây cáp), tránh bản qua đầu.",
            "shoulder_shrug": "Tạ nhẹ, nhún thẳng lên xuống, không xoay vai.",
            "squat": "Không đặt tạ đòn sau gáy; dùng máy, goblet tạ nhẹ hoặc squat không tạ.",
        },
        safer=["knee_extension", "knee_flexion", "calf_raise", "hip_abduction", "hip_adduction",
               "hip_extension_isolation", "core_flexion"],
        red_flags=[
            "Đau vai đột ngột hoặc rất dữ dội",
            "Không nhấc hoặc cử động được cánh tay",
            "Vai/cánh tay biến dạng hoặc sưng to",
            "Tê, kim châm kéo dài hoặc mất cảm giác ở tay/vai",
            "Vai hoặc cánh tay nóng hay lạnh bất thường khi sờ",
            "Đau bắt đầu sau chấn thương hoặc ngã",
            "Đau dữ dội cả hai vai",
            "Sốt hoặc cảm thấy không khỏe kèm đau vai",
            "Đau vai/cánh tay trái kèm đau tức ngực, khó thở, vã mồ hôi (gọi cấp cứu 115)",
        ],
        advice="Ngừng các bài làm đau vai; vẫn có thể giữ vận động nhẹ nhàng thay vì bất động hoàn toàn và tránh tạ nặng, bài gắng sức cho vai. Có thể tiếp tục tập chân và cardio không dùng tay nếu không gây đau. Đau không đỡ sau khoảng 2 tuần, nặng dần, hoặc có dấu hiệu cảnh báo thì gặp bác sĩ hoặc chuyên viên vật lý trị liệu.",
        sources=[NHS["shoulder"], NHS["chest"]],
    ),
    "elbow": dict(
        avoid=["elbow_flexion", "elbow_extension"],
        modify={
            "horizontal_push": "Giảm tạ, giới hạn độ sâu; dừng nếu đau khuỷu.",
            "vertical_push": "Giảm tạ hoặc tạm bỏ; không khóa khuỷu mạnh ở đỉnh.",
            "horizontal_pull": "Giảm tạ, cầm nhẹ tay (có thể dùng dây quấn cổ tay khi được hướng dẫn), dừng nếu đau.",
            "vertical_pull": "Đổi kéo xà sang lat pulldown tạ nhẹ, không treo người lâu.",
            "wrist_forearm": "Tạm bỏ bài bóp tay/cuốn cổ tay nặng; chỉ làm nếu hoàn toàn không đau.",
            "carry": "Tạ nhẹ, quãng ngắn, hoặc tạm bỏ.",
        },
        safer=["knee_extension", "knee_flexion", "calf_raise", "hip_abduction", "hip_adduction",
               "hip_extension_isolation", "core_flexion", "cardio"],
        red_flags=[
            "Đau sau va chạm mạnh, ngã hoặc nghe tiếng rắc",
            "Khuỷu biến dạng hoặc sưng to",
            "Tê, kim châm ở cánh tay hoặc ngón tay",
            "Đau dữ dội",
            "Khớp sưng nóng đỏ kèm sốt hoặc mệt mỏi",
            "Không duỗi hoặc gập được khuỷu",
        ],
        advice="Ngừng bài làm đau khuỷu, giảm việc cầm nắm nặng; vẫn có thể giữ cánh tay vận động nhẹ và tập phần thân dưới nếu không đau. Đau không đỡ sau vài tuần hoặc có dấu hiệu cảnh báo thì gặp bác sĩ hoặc chuyên viên vật lý trị liệu.",
        sources=[NHS["elbow"], NHS["sprain"]],
    ),
    "wrist": dict(
        avoid=["wrist_forearm"],
        modify={
            "horizontal_push": "Hít đất trên tay cầm hoặc nắm đấm để cổ tay thẳng, hoặc dùng máy; giảm tạ.",
            "vertical_push": "Giảm tạ, giữ cổ tay thẳng, hoặc tạm bỏ.",
            "vertical_pull": "Giảm tạ, không treo người lâu; dừng nếu đau cổ tay.",
            "carry": "Tạ nhẹ hoặc tạm bỏ.",
            "core_anti_extension": "Đổi sang plank cẳng tay để không chống lên cổ tay.",
            "elbow_flexion": "Tạ nhẹ, cổ tay giữ thẳng; có thể dùng máy hoặc dây cáp.",
            "elbow_extension": "Dùng dây cáp tay cầm dây thừng, cổ tay thẳng, tạ nhẹ.",
        },
        safer=["knee_extension", "knee_flexion", "hip_abduction", "hip_adduction",
               "hip_extension_isolation", "calf_raise", "cardio"],
        red_flags=[
            "Đau cổ tay dữ dội",
            "Nghe tiếng rắc, lạo xạo hoặc bật lúc chấn thương",
            "Không cử động được cổ tay hoặc không cầm nắm được sau ngã/chấn thương",
            "Biến dạng hoặc sưng nhiều",
            "Tê, kim châm ở bàn tay hoặc cổ tay",
            "Sưng nóng đỏ kèm sốt, ớn lạnh, cảm thấy không khỏe",
            "Đau làm choáng, chóng mặt hoặc buồn nôn",
            "Bàn tay đổi màu đột ngột",
        ],
        advice="Ngừng bài làm đau cổ tay và tránh chống tay/cầm tạ nặng; vẫn có thể tập thân dưới và cardio không chống tay nếu không đau. Đau không đỡ sau khoảng 2 tuần, nặng dần, hoặc có dấu hiệu cảnh báo thì gặp bác sĩ hoặc chuyên viên vật lý trị liệu.",
        sources=[NHS["wrist"], NHS["sprain"]],
    ),
    "neck": dict(
        avoid=["neck"],
        modify={
            "shoulder_raise": "Tạ nhẹ, không nhún vai lên tai; dừng nếu cổ đau.",
            "shoulder_shrug": "Tạm bỏ hoặc tạ rất nhẹ.",
            "core_flexion": "Không đan tay kéo đầu; giữ cổ thẳng, hoặc đổi sang plank/dead bug.",
            "squat": "Không đặt tạ đòn lên cổ/vai sau; dùng máy hoặc squat không tạ.",
            "carry": "Tạ nhẹ, vai hạ thấp, không nhún vai.",
        },
        safer=["knee_extension", "knee_flexion", "hip_abduction", "hip_adduction", "cardio"],
        red_flags=[
            "Tê, kim châm, yếu hoặc lạnh ở cánh tay",
            "Đau cổ sau ngã, va đập hoặc tai nạn",
            "Đau cổ kèm sốt, đau đầu dữ dội hoặc cứng cổ không cúi được",
            "Đau cổ kèm đau ngực, khó thở hoặc lan xuống hàm/tay (gọi cấp cứu 115)",
            "Đau không đỡ sau vài tuần",
        ],
        advice="Ngừng bài tải trực tiếp lên cổ, tránh giữ một tư thế cổ quá lâu; giữ cổ vận động nhẹ nhàng trong phạm vi không đau. Đau kéo dài quá vài tuần, có tê/yếu tay hoặc dấu hiệu cảnh báo thì gặp bác sĩ hoặc chuyên viên vật lý trị liệu.",
        sources=[NHS["neck"], NHS["chest"]],
    ),
    "upper_back": dict(
        avoid=["horizontal_pull"],
        modify={
            "vertical_push": "Ngồi tựa lưng, tạ nhẹ, hoặc tạm bỏ.",
            "vertical_pull": "Lat pulldown tạ nhẹ, không kéo ra sau gáy.",
            "carry": "Tạ nhẹ, quãng ngắn, hoặc tạm bỏ.",
            "core_rotation": "Tạm bỏ xoay có tải; chỉ xoay nhẹ không tải nếu không đau.",
            "shoulder_raise": "Tạ nhẹ, ngồi tựa lưng.",
            "shoulder_shrug": "Tạ nhẹ hoặc tạm bỏ.",
            "neck": "Tạm bỏ bài cổ có tải.",
        },
        safer=["knee_extension", "knee_flexion", "hip_abduction", "hip_adduction", "calf_raise", "cardio"],
        red_flags=[
            "Đau giữa hai bả vai (không phải lưng dưới) - cần được khám",
            "Đau ngực, khó thở, đau lan ra tay/hàm (gọi cấp cứu 115)",
            "Đau sau tai nạn hoặc ngã",
            "Đau tăng về đêm, không đỡ khi nghỉ",
            "Sốt, ớn lạnh, sụt cân không rõ lý do kèm đau lưng",
            "Có khối u, sưng hoặc thay đổi hình dáng lưng",
        ],
        advice="Ngừng bài làm đau lưng trên; giữ vận động nhẹ như đi bộ nếu không đau. Đau giữa hai bả vai nên được bác sĩ khám; đau kèm đau ngực hay khó thở là tình huống cấp cứu.",
        sources=[NHS["back"], NHS["chest"]],
    ),
    "lower_back": dict(
        avoid=["hinge", "core_rotation", "squat", "carry"],
        modify={
            "vertical_push": "Ngồi có tựa lưng, tạ nhẹ; không ưỡn lưng khi đẩy.",
            "horizontal_pull": "Đổi row cúi người sang row ngồi máy có tựa ngực, tạ nhẹ.",
            "core_flexion": "Tạm bỏ sit-up/crunch; nếu không đau có thể làm bài giữ thân nhẹ như dead bug.",
            "core_anti_extension": "Plank ngắn, trên gối hoặc tựa tường; dừng nếu đau lưng.",
            "hip_abduction": "Nằm nghiêng hoặc máy ngồi có tựa, tạ nhẹ.",
            "hip_extension_isolation": "Glute bridge không tạ, không ưỡn lưng ở đỉnh; dừng nếu đau.",
            "lunge": "Tạm bỏ hoặc làm không tạ, biên độ ngắn, có chỗ vịn.",
        },
        safer=["cardio", "knee_extension", "calf_raise"],
        red_flags=[
            "Tê, yếu, kim châm ở một hoặc cả hai chân",
            "Mất cảm giác vùng quanh hậu môn/bộ phận sinh dục",
            "Bí tiểu, khó tiểu hoặc mất kiểm soát tiểu tiện/đại tiện",
            "Đau sau tai nạn, ngã hoặc va đập mạnh",
            "Đau tăng khi nằm hoặc làm thức giấc về đêm",
            "Sốt, ớn lạnh hoặc người mệt mỏi kèm đau lưng",
            "Đau dữ dội đột ngột hoặc nặng nhanh",
            "Đau lan xuống chân quá gối",
            "Sụt cân không rõ lý do, tiền sử ung thư",
            "Khó đi lại hoặc giữ thăng bằng",
            "Đau lưng kèm đau ngực",
        ],
        advice="Ngừng bài nâng nặng và xoay thân có tải; tránh nằm nghỉ lâu, giữ vận động nhẹ như đi bộ, bơi trong phạm vi không đau. Bài tăng sức mạnh và kéo giãn chỉ nên bắt đầu lại khi đỡ đau, tốt nhất theo hướng dẫn chuyên viên vật lý trị liệu. Đau trên 4 tuần, nặng dần hoặc có dấu hiệu cảnh báo thì gặp bác sĩ; tê/yếu chân, rối loạn tiểu tiện là cấp cứu.",
        sources=[NHS["back"], MEDLINE_LBP],
    ),
    "hip": dict(
        avoid=["squat", "hinge", "lunge", "hip_abduction", "hip_adduction", "hip_extension_isolation"],
        modify={
            "carry": "Tạ nhẹ, quãng ngắn, hoặc tạm bỏ (tránh mang vác nặng).",
            "core_flexion": "Tránh sit-up nâng cả thân (dùng cơ gập hông); crunch biên độ nhỏ nếu không đau.",
            "core_rotation": "Tạm bỏ xoay có tải.",
            "knee_flexion": "Leg curl ngồi tạ nhẹ thay vì nằm sấp; dừng nếu đau hông.",
            "cardio": "Ưu tiên xe đạp tại chỗ yên cao, bơi hoặc đi bộ chậm; tránh chạy nhảy.",
        },
        safer=["horizontal_push", "vertical_pull", "elbow_flexion", "elbow_extension",
               "shoulder_raise", "wrist_forearm"],
        red_flags=[
            "Đau dữ dội sau ngã hoặc chấn thương",
            "Không đi được hoặc không chịu được sức nặng lên chân",
            "Tê, kim châm ở hông hoặc chân sau chấn thương",
            "Đau dữ dội đột ngột không rõ nguyên nhân",
            "Hông sưng nóng, da đổi màu",
            "Sốt, ớn lạnh, cảm thấy không khỏe kèm đau hông",
        ],
        advice="Ngừng bài làm đau hông; vẫn vận động nhẹ nhàng nhưng không quá sức, tránh mang vác nặng. Có thể tập thân trên ở tư thế ngồi nếu không đau. Đau không đỡ sau khoảng 2 tuần, ảnh hưởng sinh hoạt/giấc ngủ, hoặc có dấu hiệu cảnh báo thì gặp bác sĩ hoặc chuyên viên vật lý trị liệu.",
        sources=[NHS["hip"]],
    ),
    "knee": dict(
        avoid=["squat", "lunge", "knee_extension", "knee_flexion"],
        modify={
            "hinge": "Chỉ làm RDL tạ nhẹ, gối hơi chùng cố định; dừng nếu đau gối.",
            "carry": "Tạ nhẹ, quãng ngắn, mặt phẳng; hoặc tạm bỏ.",
            "calf_raise": "Nhón gót ngồi trên máy, tạ nhẹ.",
            "hip_adduction": "Đặt đệm phía trên gối hoặc tạm bỏ.",
            "hip_extension_isolation": "Glute bridge không tạ, góc gối thoải mái; dừng nếu đau.",
            "cardio": "Tránh chạy, nhảy, leo dốc; nếu không đau thì đạp xe nhẹ hoặc bơi.",
        },
        safer=["horizontal_push", "vertical_pull", "horizontal_pull", "elbow_flexion",
               "elbow_extension", "shoulder_raise", "wrist_forearm"],
        red_flags=[
            "Gối rất đau",
            "Không cử động được gối hoặc không chịu được sức nặng",
            "Gối sưng to hoặc biến dạng",
            "Gối bị kẹt (khóa) hoặc khuỵu xuống",
            "Sốt, ớn lạnh kèm gối đỏ, nóng",
            "Đau sau va chạm, xoắn gối hoặc ngã, nhất là nghe tiếng rắc",
        ],
        advice="Ngừng bài làm đau gối và hạn chế dồn sức nặng lên gối; có thể tập thân trên ở tư thế ngồi nếu không đau. Tiếng lục cục không đau thường không đáng lo, nhưng gối kẹt hoặc khuỵu thì cần khám. Đau không đỡ sau vài tuần hoặc có dấu hiệu cảnh báo thì gặp bác sĩ hoặc chuyên viên vật lý trị liệu.",
        sources=[NHS["knee"], NHS["sprain"]],
    ),
    "ankle": dict(
        avoid=["calf_raise"],
        modify={
            "squat": "Giảm độ sâu, tạ nhẹ hoặc không tạ; dừng nếu đau cổ chân.",
            "lunge": "Tạm bỏ (đòi hỏi thăng bằng một chân).",
            "carry": "Tạm bỏ mang vác khi đi lại.",
            "cardio": "Tránh chạy và bài gắng sức trong giai đoạn đầu; nếu không đau có thể đạp xe nhẹ hoặc bơi.",
        },
        safer=["horizontal_push", "vertical_pull", "horizontal_pull", "elbow_flexion",
               "elbow_extension", "wrist_forearm"],
        red_flags=[
            "Đau cổ chân dữ dội",
            "Choáng, chóng mặt hoặc buồn nôn vì đau",
            "Cổ chân/bàn chân biến dạng, lệch góc",
            "Nghe tiếng rắc, lạo xạo hoặc bật lúc chấn thương",
            "Không đi được hoặc không đứng được trên chân đó",
            "Tê, kim châm ở bàn chân; da tái xanh hoặc lạnh",
            "Sưng, bầm lan rộng hoặc tăng dần",
            "Đau bàn chân/cổ chân ở người có bệnh tiểu đường",
        ],
        advice="Ngừng bài tải cổ chân; với bong gân, mấy ngày đầu nên nghỉ bài tập, tránh chạy và gắng sức, sau đó cử động nhẹ khi đỡ đau. Có thể tập thân trên ở tư thế ngồi nếu không đau. Không đỡ sau khoảng 2 tuần hoặc có dấu hiệu cảnh báo thì gặp bác sĩ hoặc chuyên viên vật lý trị liệu.",
        sources=[NHS["ankle"], NHS["sprain"]],
    ),
}

GENERAL = {
    "joint": "general",
    "avoid_patterns": [],
    "modify_patterns": [],
    "safer_patterns": [],
    "stop_all_training_on_red_flag": True,
    "red_flags_vi": [
        "Đau, tức, thắt hoặc bỏng rát ở ngực, nhất là lan ra tay, cổ, hàm, lưng (gọi cấp cứu 115)",
        "Khó thở bất thường, không tương xứng mức gắng sức",
        "Chóng mặt, choáng váng, muốn ngất hoặc ngất",
        "Tim đập loạn nhịp, hồi hộp bất thường",
        "Vã mồ hôi lạnh, buồn nôn kèm đau ngực",
        "Tê, yếu đột ngột một bên người, méo miệng, nói khó",
        "Đau đầu dữ dội đột ngột khi gắng sức",
        "Đang mang thai và thấy khó chịu, quá nóng, đau bụng, ra máu hoặc ra dịch",
    ],
    "clearance_required_vi": [
        "Đang mang thai hoặc mới sinh: hỏi bác sĩ/nữ hộ sinh trước khi tập hoặc đổi chương trình; báo cho huấn luyện viên; tránh bài có nguy cơ ngã/va đập, không tập lúc đói, không bắt đầu bài cường độ cao mới",
        "Sau phẫu thuật hoặc sau chấn thương nặng: chỉ tập theo chỉ định của bác sĩ phẫu thuật/chuyên viên vật lý trị liệu",
        "Bệnh tim mạch, tăng huyết áp chưa kiểm soát, từng đau ngực/ngất khi gắng sức: cần bác sĩ đồng ý trước khi tập",
        "Bệnh mạn tính khác (tiểu đường, bệnh phổi, loãng xương...) hoặc đang dùng thuốc ảnh hưởng tim mạch: hỏi bác sĩ về mức độ tập phù hợp",
    ],
    "red_flags_needs": "Dừng tập ngay; với đau ngực hoặc dấu hiệu đột quỵ gọi cấp cứu 115.",
    "advice_vi": "Khi có bất kỳ dấu hiệu cảnh báo nào, dừng toàn bộ buổi tập, nghỉ ở tư thế an toàn và tìm trợ giúp y tế; đau ngực kéo dài, lan, hoặc kèm khó thở, vã mồ hôi, chóng mặt là cấp cứu (gọi 115). Các tình huống mang thai, sau phẫu thuật, bệnh tim mạch hoặc huyết áp chưa kiểm soát cần bác sĩ đồng ý trước khi AI Coach gợi ý bài tập cụ thể.",
    "sources": [NHS["chest"], NHS["pregnancy"], NHS["back"]],
}
GENERAL.pop("red_flags_needs")

def main():
    jl_items = [
        {"movement_pattern": p, "joints": [{"joint": j, "load": l} for j, l in joints], "note": note}
        for p, (joints, note) in LOAD.items()
    ]
    jl = {"$meta": {
        "source_name": "VieGym - bảng tải khớp theo kiểu chuyển động (tự soạn, chưa được chuyên gia duyệt)",
        "source_url": "",
        "description": "Mức tải tương đối lên khớp của từng movement_pattern. high = khớp chịu tải chính; moderate = khớp đỡ/ổn định hoặc chịu tải tùy biến thể. Khớp không liệt kê coi như tải thấp. Dùng cho truy vấn đồ thị, không phải đánh giá y khoa.",
        **META_COMMON,
        "note": "Phân loại dựa trên giải phẫu chức năng và kinh nghiệm huấn luyện phổ biến; chưa đối chiếu nguồn chính thức cụ thể cho từng ô, cần huấn luyện viên/chuyên viên vật lý trị liệu duyệt.",
    }, "items": jl_items}

    pr_items = []
    for joint, r in RULES.items():
        pr_items.append({
            "joint": joint,
            "avoid_patterns": r["avoid"],
            "modify_patterns": [{"pattern": p, "how_vi": h} for p, h in r["modify"].items()],
            "safer_patterns": r["safer"],
            "red_flags_vi": r["red_flags"],
            "advice_vi": r["advice"],
            "sources": r["sources"],
        })
    pr_items.append(GENERAL)
    pr = {"$meta": {
        "source_name": "VieGym - quy tắc an toàn khi đau khớp (tự soạn, thận trọng)",
        "source_url": "https://www.nhs.uk/conditions/",
        "description": "Gợi ý tránh/điều chỉnh bài theo khớp đang đau. Nguyên tắc: không tập xuyên đau; avoid = tạm ngừng; modify = chỉ làm nếu hoàn toàn không đau theo cách ghi; safer = ít tải khớp đó nhưng vẫn dừng nếu đau. Có red flag → dừng tập, khuyên đi khám, AI Coach không gợi ý bài. Không chẩn đoán, không nêu thuốc/liều, không hứa phục hồi (BR-AI09).",
        **META_COMMON,
        "sources_checked": sorted(set(NHS.values()) | {MEDLINE_LBP}),
    }, "items": pr_items}

    OUT.mkdir(parents=True, exist_ok=True)
    for name, data in (("joint_load.json", jl), ("pain_rules.json", pr)):
        (OUT / name).write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print("ok")

main()
