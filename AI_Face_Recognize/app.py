import os
import uuid
import json
import time
from pathlib import Path
import psycopg
import numpy as np
import cv2
from fastapi import FastAPI, UploadFile, File, Form, Header, HTTPException
from fastapi.middleware.cors import CORSMiddleware
from insightface.app import FaceAnalysis

app = FastAPI(title="ECMS Face AI Service")

app.add_middleware(
    CORSMiddleware,
    allow_origins=["*"],
    allow_credentials=False,
    allow_methods=["*"],
    allow_headers=["*"],
)

DATABASE_URL = os.getenv("DATABASE_URL")
if not DATABASE_URL:
    raise RuntimeError("Missing required environment variable: DATABASE_URL")

INTERNAL_API_KEY = os.getenv("AI_INTERNAL_KEY", "ecms-secret-key")
STORAGE_DIR = Path(os.getenv("AI_STORAGE_DIR", "storage/faces")).resolve()
MODEL_NAME = os.getenv("AI_MODEL_NAME", "buffalo_s")
# Giảm DET_SIZE xuống 320 nếu camera gửi ảnh nhỏ để chạy nhanh hơn
DET_SIZE = int(os.getenv("AI_DET_SIZE", "320")) 
MATCH_THRESHOLD = float(os.getenv("AI_MATCH_THRESHOLD", "0.55"))
UNCERTAIN_THRESHOLD = float(os.getenv("AI_UNCERTAIN_THRESHOLD", "0.42"))

STORAGE_DIR.mkdir(parents=True, exist_ok=True)

# Sử dụng CPUExecutionProvider (Nếu có GPU, hãy đổi thành CUDAExecutionProvider để nhanh hơn nữa)
face_app = FaceAnalysis(name=MODEL_NAME, providers=["CPUExecutionProvider"])
face_app.prepare(ctx_id=-1, det_size=(DET_SIZE, DET_SIZE))


def get_conn():
    return psycopg.connect(DATABASE_URL, autocommit=True)


def verify_key(x_internal_key: str):
    if x_internal_key != INTERNAL_API_KEY:
        raise HTTPException(status_code=401, detail="Invalid internal API key")


def decode_image(file_bytes: bytes):
    arr = np.frombuffer(file_bytes, np.uint8)
    img = cv2.imdecode(arr, cv2.IMREAD_COLOR)
    if img is None:
        raise HTTPException(status_code=400, detail="File ảnh không hợp lệ")
    return img


def parse_candidate_ids(raw_value: str) -> set[int]:
    cleaned = raw_value.strip() if raw_value else "[]"
    if not cleaned:
        cleaned = "[]"
    try:
        parsed = json.loads(cleaned)
    except json.JSONDecodeError as exc:
        raise HTTPException(status_code=400, detail="Invalid candidate_student_ids JSON") from exc

    if not isinstance(parsed, list):
        raise HTTPException(status_code=400, detail="candidate_student_ids must be a JSON array")

    result: set[int] = set()
    for item in parsed:
        try:
            result.add(int(item))
        except (TypeError, ValueError) as exc:
            raise HTTPException(status_code=400, detail="Each candidate student ID must be an integer") from exc
    return result


@app.get("/health")
def health():
    return {"status": "UP", "model": MODEL_NAME}


@app.post("/api/v1/faces/enroll")
async def enroll_face(
    external_student_id: int = Form(...),
    student_code: str = Form(...),
    full_name: str = Form(None),
    enrolled_by_account_id: int = Form(None),
    subject_type: str = Form("STUDENT"),
    image: UploadFile = File(...),
    x_internal_key: str = Header(...)
):
    verify_key(x_internal_key)
    img = decode_image(await image.read())

    faces = face_app.get(img)
    if len(faces) == 0:
        raise HTTPException(status_code=400, detail="Không phát hiện khuôn mặt trong ảnh")
    if len(faces) > 1:
        raise HTTPException(status_code=400, detail="Ảnh đăng ký chỉ được chứa 1 khuôn mặt")

    face = faces[0]
    emb = np.asarray(face.normed_embedding, dtype=np.float64).tolist()
    bbox = [float(x) for x in face.bbox]

    file_name = f"{student_code}_{uuid.uuid4()}.jpg"
    file_path = STORAGE_DIR / file_name
    if not cv2.imwrite(str(file_path), img):
        raise HTTPException(status_code=500, detail="Không thể lưu file ảnh khuôn mặt")

    with get_conn() as conn:
        with conn.cursor() as cur:
            cur.execute("""
                INSERT INTO face_profiles (
                    subject_type, external_student_id, student_code, full_name, status, enrolled_by_account_id
                )
                VALUES (%s, %s, %s, %s, 'ACTIVE', %s)
                ON CONFLICT (subject_type, external_student_id)
                DO UPDATE SET
                    student_code = EXCLUDED.student_code,
                    full_name = COALESCE(EXCLUDED.full_name, face_profiles.full_name),
                    status = 'ACTIVE',
                    updated_at = CURRENT_TIMESTAMP
                RETURNING id
            """, (subject_type, external_student_id, student_code, full_name, enrolled_by_account_id))
            profile_id = cur.fetchone()[0]

            cur.execute("""
                UPDATE face_samples
                SET is_primary = FALSE
                WHERE profile_id = %s AND is_primary = TRUE
            """, (profile_id,))

            cur.execute("""
                INSERT INTO face_samples (
                    profile_id, image_path, file_size, mime_type, model_version, embedding, det_score, bbox_json, is_primary
                )
                VALUES (%s, %s, %s, %s, %s, %s, %s, %s::jsonb, TRUE)
                RETURNING id
            """, (
                profile_id,
                str(file_path),
                file_path.stat().st_size,
                image.content_type or "image/jpeg",
                MODEL_NAME,
                emb,
                float(face.det_score),
                json.dumps({"bbox": bbox})
            ))
            sample_id = cur.fetchone()[0]

    return {
        "profileId": profile_id,
        "sampleId": sample_id,
        "externalStudentId": external_student_id,
        "studentCode": student_code,
        "detScore": round(float(face.det_score), 4)
    }


@app.post("/api/v1/faces/recognize")
async def recognize_faces(
    context_type: str = Form("CLASS_ATTENDANCE"),
    external_course_id: int = Form(None),
    external_session_id: int = Form(None),
    requested_by_account_id: int = Form(None),
    candidate_student_ids: str = Form("[]"),
    image: UploadFile = File(...),
    x_internal_key: str = Header(...)
):
    verify_key(x_internal_key)
    start_ts = time.time()
    request_id = str(uuid.uuid4())
    
    # Đọc ảnh
    img = decode_image(await image.read())
    candidate_ids = parse_candidate_ids(candidate_student_ids)

    try:
        # 1. Nhận diện khuôn mặt
        faces = face_app.get(img)

        with get_conn() as conn:
            with conn.cursor() as cur:
                if candidate_ids:
                    cur.execute("""
                        SELECT fp.id, fp.external_student_id, fp.student_code, fs.embedding
                        FROM face_samples fs
                        JOIN face_profiles fp ON fp.id = fs.profile_id
                        WHERE fp.status = 'ACTIVE'
                          AND fs.is_primary = TRUE
                          AND fs.model_version = %s
                          AND fp.external_student_id = ANY(%s)
                    """, (MODEL_NAME, list(candidate_ids)))
                else:
                    cur.execute("""
                        SELECT fp.id, fp.external_student_id, fp.student_code, fs.embedding
                        FROM face_samples fs
                        JOIN face_profiles fp ON fp.id = fs.profile_id
                        WHERE fp.status = 'ACTIVE'
                          AND fs.is_primary = TRUE
                          AND fs.model_version = %s
                    """, (MODEL_NAME,))

                rows = cur.fetchall()
                
                # 2. CHUYỂN GALLERY SANG MA TRẬN NUMPY ĐỂ TÍNH TOÁN SIÊU TỐC
                if not rows:
                    gallery_ids = []
                    gallery_matrix = np.empty((0, 512), dtype=np.float32) 
                else:
                    gallery_ids = [(row[0], row[1], row[2]) for row in rows]
                    gallery_matrix = np.vstack([np.asarray(row[3], dtype=np.float32) for row in rows])

                raw_results = []
                for idx, face in enumerate(faces):
                    q_emb = np.asarray(face.normed_embedding, dtype=np.float32)
                    
                    if len(gallery_ids) > 0:
                        # Phép nhân ma trận Vectorized (C++, cực nhanh)
                        sims = np.dot(gallery_matrix, q_emb)
                        best_idx = int(np.argmax(sims))
                        best_sim = float(sims[best_idx])
                        best_profile_id, best_student_id, best_student_code = gallery_ids[best_idx]
                    else:
                        best_sim = -1.0
                        best_profile_id = None
                        best_student_id = None
                        best_student_code = None

                    raw_results.append({
                        "faceIndex": idx,
                        "bbox": [float(x) for x in face.bbox],
                        "profileId": best_profile_id,
                        "externalStudentId": best_student_id,
                        "studentCode": best_student_code,
                        "similarity": round(best_sim, 4) if best_student_id is not None else None,
                        "rawSim": best_sim
                    })

                # Lọc kết quả trùng
                best_face_for_student: dict[int, int] = {}
                for item in raw_results:
                    stu_id = item["externalStudentId"]
                    if stu_id is not None and item["rawSim"] >= MATCH_THRESHOLD:
                        prev_idx = best_face_for_student.get(stu_id)
                        if prev_idx is None or item["rawSim"] > raw_results[prev_idx]["rawSim"]:
                            best_face_for_student[stu_id] = item["faceIndex"]

                match_items = []
                matched_cnt = 0
                uncertain_cnt = 0
                unmatched_cnt = 0

                for item in raw_results:
                    stu_id = item["externalStudentId"]
                    sim = item["rawSim"]

                    if stu_id is not None and sim >= MATCH_THRESHOLD:
                        if best_face_for_student.get(stu_id) == item["faceIndex"]:
                            m_status = "MATCHED"
                            matched_cnt += 1
                        else:
                            m_status = "UNCERTAIN"
                            uncertain_cnt += 1
                    elif stu_id is not None and sim >= UNCERTAIN_THRESHOLD:
                        m_status = "UNCERTAIN"
                        uncertain_cnt += 1
                    else:
                        m_status = "UNKNOWN"
                        unmatched_cnt += 1
                        item["profileId"] = None
                        item["externalStudentId"] = None
                        item["studentCode"] = None
                        item["similarity"] = None

                    match_items.append({
                        "faceIndex": item["faceIndex"],
                        "bbox": item["bbox"],
                        "profileId": item["profileId"],
                        "externalStudentId": item["externalStudentId"],
                        "studentCode": item["studentCode"],
                        "similarity": item["similarity"],
                        "status": m_status
                    })

                latency_ms = int((time.time() - start_ts) * 1000)

                cur.execute("""
                    INSERT INTO recognition_logs (
                        request_id, context_type, external_course_id, external_session_id,
                        requested_by_account_id, model_version, match_threshold, uncertain_threshold,
                        detected_faces_count, matched_count, uncertain_count, unmatched_count,
                        latency_ms, status
                    )
                    VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, %s, 'SUCCESS')
                    RETURNING id
                """, (
                    request_id, context_type, external_course_id, external_session_id,
                    requested_by_account_id, MODEL_NAME, MATCH_THRESHOLD, UNCERTAIN_THRESHOLD,
                    len(faces), matched_cnt, uncertain_cnt, unmatched_cnt, latency_ms
                ))
                log_id = cur.fetchone()[0]

                for item in match_items:
                    cur.execute("""
                        INSERT INTO recognition_matches (
                            recognition_log_id, face_index, face_bbox, matched_profile_id,
                            external_student_id, student_code, similarity_score, match_status
                        )
                        VALUES (%s, %s, %s::jsonb, %s, %s, %s, %s, %s)
                    """, (
                        log_id,
                        item["faceIndex"],
                        json.dumps({"bbox": item["bbox"]}),
                        item["profileId"],
                        item["externalStudentId"],
                        item["studentCode"],
                        item["similarity"],
                        item["status"]
                    ))

        return {
            "requestId": request_id,
            "recognitionLogId": log_id,
            "latencyMs": latency_ms,
            "detectedFacesCount": len(faces),
            "matches": match_items
        }
    except HTTPException:
        raise
    except Exception as exc:
        latency_ms = int((time.time() - start_ts) * 1000)
        try:
            with get_conn() as conn:
                with conn.cursor() as cur:
                    cur.execute("""
                        INSERT INTO recognition_logs (
                            request_id, context_type, external_course_id, external_session_id,
                            requested_by_account_id, model_version, match_threshold, uncertain_threshold,
                            latency_ms, status, error_message
                        )
                        VALUES (%s, %s, %s, %s, %s, %s, %s, %s, %s, 'FAILED', %s)
                    """, (
                        request_id, context_type, external_course_id, external_session_id,
                        requested_by_account_id, MODEL_NAME, MATCH_THRESHOLD, UNCERTAIN_THRESHOLD,
                        latency_ms, str(exc)
                    ))
        except Exception:
            pass
        raise HTTPException(status_code=500, detail=f"Face recognition error: {exc}") from exc


@app.post("/api/v1/faces/recognition-matches/mark-applied")
def mark_applied(
    recognition_log_id: int = Form(...),
    external_student_id: int = Form(...),
    external_attendance_id: int = Form(None),
    x_internal_key: str = Header(...)
):
    verify_key(x_internal_key)
    with get_conn() as conn:
        with conn.cursor() as cur:
            cur.execute("""
                UPDATE recognition_matches
                SET applied_to_attendance = TRUE,
                    external_attendance_id = %s
                WHERE recognition_log_id = %s
                  AND external_student_id = %s
                  AND match_status = 'MATCHED'
            """, (external_attendance_id, recognition_log_id, external_student_id))
    return {"updated": True}