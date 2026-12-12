package com.tabtab.deskreal.score

import android.content.Context
import android.graphics.ImageDecoder
import android.net.Uri
import android.util.Log
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.storage.FirebaseStorage
import com.tabtab.deskreal.auth.await
import java.nio.ByteBuffer
import kotlin.math.max
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

class CertificationScoreService(
    private val db: FirebaseFirestore = FirebaseFirestore.getInstance(),
    private val storage: FirebaseStorage = FirebaseStorage.getInstance(),
    private val calculator: ScoreCalculator = DeskVisibilityScoreCalculator()
) {
    suspend fun calculateOrNull(
        context: Context,
        uid: String,
        photoUri: Uri
    ): Int? {
        // 점수 계산은 최대 5초 기다린다.
        return withTimeoutOrNull(5_000L) {
            try {
                val referenceUrl = db.collection("users")
                    .document(uid)
                    .get()
                    .await()
                    .getString("referencePhotoUrl")
                    ?.takeIf { it.isNotBlank() }
                    ?: return@withTimeoutOrNull null

                val bytes = storage.getReferenceFromUrl(referenceUrl)
                    .getBytes(5L * 1024 * 1024)
                    .await()

                val referenceBitmap = withContext(Dispatchers.Default) {
                    val source = ImageDecoder.createSource(
                        ByteBuffer.wrap(bytes)
                    )

                    ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE

                        val longSide = max(
                            info.size.width,
                            info.size.height
                        )
                        decoder.setTargetSampleSize(
                            max(1, longSide / 512)
                        )
                    }
                }

                val missionBitmap = loadBitmap(
                    context = context,
                    uri = photoUri,
                    maxSize = 512
                )

                calculator.calculate(
                    reference = referenceBitmap,
                    mission = missionBitmap
                )
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                Log.w(
                    "CertificationScoreService",
                    "Similarity score calculation failed",
                    exception
                )
                null
            }
        }
    }
}
