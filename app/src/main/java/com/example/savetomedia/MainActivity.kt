package com.example.savetomedia

import android.Manifest
import android.app.AlertDialog
import android.app.ProgressDialog
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.widget.Button
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.content.FileProvider
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.jvm.Throws

class MainActivity : AppCompatActivity() {

    private lateinit var currentPhotoPath: String
    private var currentVideoUri: Uri? = null
    private var recordedVideoFile: File? = null
    private lateinit var progressDialog: ProgressDialog

    // Permission request launcher
    private val requestPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { permissions ->
        if (permissions.all { it.value }) {
            showMediaSelectionDialog()
        } else {
            Toast.makeText(this, "Permission denied", Toast.LENGTH_LONG).show()
        }
    }

    // Image capture launcher
    private val takePictureLauncher = registerForActivityResult(
        ActivityResultContracts.TakePicture()
    ) { success ->
        if (success) {
            progressDialog.setMessage("Saving image...")
            progressDialog.show()
            saveImageToGallery(currentPhotoPath)
        }
    }

    // Video capture launcher
    private val takeVideoLauncher = registerForActivityResult(
        ActivityResultContracts.CaptureVideo()
    ) { success ->
        if (success) {
            progressDialog.setMessage("Saving video...")
            progressDialog.show()
            // The video was recorded, now save it to our desired location
            recordedVideoFile?.let { videoFile ->
                saveVideoToGallery(videoFile)
            }
        } else {
            progressDialog.dismiss()
            Toast.makeText(this, "Video recording failed", Toast.LENGTH_SHORT).show()
        }
    }

    // Image picker launcher
    private val pickImageLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            progressDialog.setMessage("Saving image...")
            progressDialog.show()
            saveMediaToStorage(it)
        }
    }

    // Video picker launcher
    private val pickVideoLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            progressDialog.setMessage("Saving video...")
            progressDialog.show()
            saveMediaToStorage(it)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContentView(R.layout.activity_main)

        // Initialize ProgressDialog AFTER setContentView
        progressDialog = ProgressDialog(this)
        progressDialog.setCancelable(false)
        progressDialog.setMessage("Processing...")

        val uploadButton: Button = findViewById(R.id.btnupload)
        uploadButton.setOnClickListener {
            checkPermission()
        }

        ViewCompat.setOnApplyWindowInsetsListener(findViewById(R.id.main)) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }
    }

    private fun checkPermission() {
        val requiredPermissions = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            arrayOf(
                Manifest.permission.READ_MEDIA_IMAGES,
                Manifest.permission.READ_MEDIA_VIDEO,
                Manifest.permission.CAMERA
            )
        } else {
            arrayOf(
                Manifest.permission.READ_EXTERNAL_STORAGE,
                Manifest.permission.WRITE_EXTERNAL_STORAGE,
                Manifest.permission.CAMERA
            )
        }

        val permissionsToRequest = requiredPermissions.filter {
            ContextCompat.checkSelfPermission(this, it) != PackageManager.PERMISSION_GRANTED
        }.toTypedArray()

        if (permissionsToRequest.isNotEmpty()) {
            requestPermissionLauncher.launch(permissionsToRequest)
        } else {
            showMediaSelectionDialog()
        }
    }

    private fun showMediaSelectionDialog() {
        val options = arrayOf("Take photo", "Record Video", "Choose from gallery")

        AlertDialog.Builder(this)
            .setTitle("Choose media")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> takePhoto()
                    1 -> recordVideo()
                    2 -> showGallerySelectionDialog()
                }
            }
            .create()
            .show()
    }

    private fun showGallerySelectionDialog() {
        val options = arrayOf("Choose image", "Choose video")

        AlertDialog.Builder(this)
            .setTitle("Select from gallery")
            .setItems(options) { _, which ->
                when (which) {
                    0 -> pickImageFromGallery()
                    1 -> pickVideoFromGallery()
                }
            }
            .create()
            .show()
    }

    private fun takePhoto() {
        try {
            val photoFile = createImageFile()
            val photoUri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                photoFile
            )
            takePictureLauncher.launch(photoUri)
        } catch (e: Exception) {
            Toast.makeText(this, "Error creating image file: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun recordVideo() {
        try {
            progressDialog.setMessage("Preparing camera...")
            progressDialog.show()

            // Create a temporary file for recording
            recordedVideoFile = createVideoFile()

            currentVideoUri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                recordedVideoFile!!
            )

            takeVideoLauncher.launch(currentVideoUri!!)

        } catch (e: Exception) {
            progressDialog.dismiss()
            Toast.makeText(this, "Error creating video file: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun pickImageFromGallery() {
        // Use Intent.ACTION_PICK for better compatibility
        val intent = Intent(Intent.ACTION_PICK, MediaStore.Images.Media.EXTERNAL_CONTENT_URI)
        pickImageLauncher.launch("image/*")
    }

    private fun pickVideoFromGallery() {
        // Use Intent.ACTION_PICK for better compatibility
        val intent = Intent(Intent.ACTION_PICK, MediaStore.Video.Media.EXTERNAL_CONTENT_URI)
        pickVideoLauncher.launch("video/*")
    }

    @Throws(Exception::class)
    private fun createImageFile(): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val storageDir = getExternalFilesDir(Environment.DIRECTORY_PICTURES)
        return File.createTempFile(
            "JPEG_${timeStamp}_",
            ".jpg",
            storageDir
        ).apply {
            currentPhotoPath = absolutePath
        }
    }

    @Throws(Exception::class)
    private fun createVideoFile(): File {
        val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
        val storageDir = getExternalFilesDir(Environment.DIRECTORY_MOVIES)
        return File.createTempFile(
            "MP4_${timeStamp}_",
            ".mp4",
            storageDir
        )
    }

    private fun saveImageToGallery(imagePath: String) {
        try {
            val file = File(imagePath)
            val contentValues = ContentValues().apply {
                put(MediaStore.Images.Media.DISPLAY_NAME, file.name)
                put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                put(MediaStore.Images.Media.RELATIVE_PATH, Environment.DIRECTORY_PICTURES)
            }

            contentResolver.insert(
                MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                contentValues
            )?.also { uri ->
                contentResolver.openOutputStream(uri)?.use { outputStream ->
                    file.inputStream().use { inputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
                progressDialog.dismiss()
                Toast.makeText(this, "Image saved to gallery", Toast.LENGTH_SHORT).show()

                // Refresh gallery to show the new image
                sendBroadcast(Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, uri))
            }
        } catch (e: Exception) {
            progressDialog.dismiss()
            Toast.makeText(this, "Error saving image: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveVideoToGallery(videoFile: File) {
        try {
            val contentValues = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, videoFile.name)
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES)
            }

            contentResolver.insert(
                MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                contentValues
            )?.also { uri ->
                contentResolver.openOutputStream(uri)?.use { outputStream ->
                    FileInputStream(videoFile).use { inputStream ->
                        inputStream.copyTo(outputStream)
                    }
                }
                progressDialog.dismiss()
                Toast.makeText(this, "Video saved to gallery", Toast.LENGTH_SHORT).show()

                // Refresh gallery to show the new video
                sendBroadcast(Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, uri))

                // Delete the temporary file
                videoFile.delete()
            }
        } catch (e: Exception) {
            progressDialog.dismiss()
            Toast.makeText(this, "Error saving video: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun saveMediaToStorage(uri: Uri) {
        try {
            val inputStream: InputStream? = contentResolver.openInputStream(uri)
            inputStream?.use { stream ->
                val timeStamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.getDefault()).format(Date())
                val mimeType = contentResolver.getType(uri)

                val (directory, extension) = when {
                    mimeType?.startsWith("image/") == true -> {
                        Pair(Environment.DIRECTORY_PICTURES, ".jpg")
                    }
                    mimeType?.startsWith("video/") == true -> {
                        Pair(Environment.DIRECTORY_MOVIES, ".mp4")
                    }
                    else -> Pair(Environment.DIRECTORY_DOWNLOADS, "")
                }

                val fileName = "media_${timeStamp}$extension"
                val outputFile = File(
                    getExternalFilesDir(directory),
                    fileName
                )

                FileOutputStream(outputFile).use { outputStream ->
                    stream.copyTo(outputStream)
                }

                progressDialog.dismiss()
                Toast.makeText(this, "Media saved successfully: $fileName", Toast.LENGTH_SHORT).show()

                // Refresh gallery if it's an image or video
                if (mimeType?.startsWith("image/") == true || mimeType?.startsWith("video/") == true) {
                    sendBroadcast(Intent(Intent.ACTION_MEDIA_SCANNER_SCAN_FILE, Uri.fromFile(outputFile)))
                }
            }
        } catch (e: Exception) {
            progressDialog.dismiss()
            Toast.makeText(this, "Error saving media: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }
}