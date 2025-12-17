package com.example.hca

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.text.SimpleDateFormat
import java.util.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            HealthTrackerTheme {
                HealthTrackerApp()
            }
        }
    }
}

@Composable
fun HealthTrackerTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = lightColorScheme(
            primary = Color(0xFF3B82F6),
            secondary = Color(0xFF8B5CF6),
            background = Color(0xFFF9FAFB)
        ),
        content = content
    )
}

enum class Screen {
    LOGIN, REGISTER, HOME, EEG, ECG, SPO2, TEMPERATURE, HISTORY, PROFILE,
    ADMIN_USERS, ADMIN_USER_DETAIL
}

data class User(
    val uid: String = "",
    val name: String = "",
    val email: String = "",
    val isAdmin: Boolean = false,
    val lastOnline: Date = Date(),
    val createdAt: Date = Date()
)

data class MeasurementRecord(
    val id: String = UUID.randomUUID().toString(),
    val userId: String = "",
    val type: String = "",
    val date: Date = Date(),
    val value: String = "",
    val notes: String = "",
    val adminComment: String = "",
    val commentedAt: Date? = null,
    val commentedBy: String = ""
)

data class AdminStats(
    val totalComments: Int = 0,
    val lastCommentDate: Date? = null,
    val lastOnline: Date = Date()
)

object FirebaseHelper {
    val auth: FirebaseAuth = FirebaseAuth.getInstance()
    val firestore: FirebaseFirestore = FirebaseFirestore.getInstance()

    suspend fun saveUser(user: User) {
        firestore.collection("users").document(user.uid).set(user).await()
    }

    suspend fun getUser(uid: String): User? {
        return try {
            val doc = firestore.collection("users").document(uid).get().await()
            doc.toObject(User::class.java)
        } catch (e: Exception) {
            null
        }
    }

    suspend fun updateUserOnline(uid: String) {
        firestore.collection("users").document(uid)
            .update("lastOnline", Date()).await()
    }

    suspend fun getAllUsers(): List<User> {
        return try {
            val snapshot = firestore.collection("users").get().await()
            snapshot.documents.mapNotNull { it.toObject(User::class.java) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun updateUserRole(uid: String, isAdmin: Boolean) {
        firestore.collection("users").document(uid)
            .update("isAdmin", isAdmin).await()
    }

    suspend fun saveMeasurement(record: MeasurementRecord) {
        firestore.collection("measurements").document(record.id).set(record).await()
    }

    suspend fun getUserMeasurements(userId: String): List<MeasurementRecord> {
        return try {
            val snapshot = firestore.collection("measurements")
                .whereEqualTo("userId", userId)
                .orderBy("date", Query.Direction.DESCENDING)
                .get().await()
            snapshot.documents.mapNotNull { it.toObject(MeasurementRecord::class.java) }
        } catch (e: Exception) {
            emptyList()
        }
    }

    suspend fun updateMeasurementComment(recordId: String, comment: String, adminUid: String) {
        firestore.collection("measurements").document(recordId)
            .update(mapOf(
                "adminComment" to comment,
                "commentedAt" to Date(),
                "commentedBy" to adminUid
            )).await()
    }

    suspend fun getAdminStats(adminUid: String): AdminStats {
        return try {
            val snapshot = firestore.collection("measurements")
                .whereEqualTo("commentedBy", adminUid)
                .get().await()

            val comments = snapshot.documents.mapNotNull {
                it.toObject(MeasurementRecord::class.java)
            }

            AdminStats(
                totalComments = comments.size,
                lastCommentDate = comments.maxByOrNull { it.commentedAt ?: Date(0) }?.commentedAt,
                lastOnline = Date()
            )
        } catch (e: Exception) {
            AdminStats()
        }
    }
}

@Composable
fun HealthTrackerApp() {
    var currentScreen by remember { mutableStateOf(Screen.LOGIN) }
    var currentUser by remember { mutableStateOf<User?>(null) }
    var selectedUserId by remember { mutableStateOf<String?>(null) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        val firebaseUser = FirebaseHelper.auth.currentUser
        if (firebaseUser != null) {
            val user = FirebaseHelper.getUser(firebaseUser.uid)
            if (user != null) {
                currentUser = user
                currentScreen = Screen.HOME
                FirebaseHelper.updateUserOnline(firebaseUser.uid)
            }
        }
    }

    when (currentScreen) {
        Screen.LOGIN -> LoginScreen(
            onNavigate = { currentScreen = it },
            onUserLoaded = { currentUser = it }
        )
        Screen.REGISTER -> RegisterScreen(
            onNavigate = { currentScreen = it },
            onUserLoaded = { currentUser = it }
        )
        Screen.HOME -> MainScreenWithNavigation(Screen.HOME, currentUser) {
            currentScreen = it
        }
        Screen.HISTORY -> MainScreenWithNavigation(Screen.HISTORY, currentUser) {
            currentScreen = it
        }
        Screen.PROFILE -> MainScreenWithNavigation(Screen.PROFILE, currentUser) {
            currentScreen = it
        }
        Screen.ADMIN_USERS -> MainScreenWithNavigation(Screen.ADMIN_USERS, currentUser) {
            selectedUserId = null
            currentScreen = it
        }
        Screen.ADMIN_USER_DETAIL -> AdminUserDetailScreen(
            userId = selectedUserId ?: "",
            currentUser = currentUser,
            onNavigate = { currentScreen = it }
        )
        Screen.EEG -> EEGScreen(currentUser) { currentScreen = it }
        Screen.ECG -> ECGScreen(currentUser) { currentScreen = it }
        Screen.SPO2 -> SpO2Screen(currentUser) { currentScreen = it }
        Screen.TEMPERATURE -> TemperatureScreen(currentUser) { currentScreen = it }
    }
}

@Composable
fun MainScreenWithNavigation(
    currentScreen: Screen,
    currentUser: User?,
    onNavigate: (Screen) -> Unit
) {
    Scaffold(
        bottomBar = {
            BottomNavigationBar(
                currentScreen = currentScreen,
                currentUser = currentUser,
                onNavigate = onNavigate
            )
        }
    ) { paddingValues ->
        Box(modifier = Modifier.padding(paddingValues)) {
            when (currentScreen) {
                Screen.HOME -> HomeScreen(currentUser, onNavigate)
                Screen.HISTORY -> HistoryScreen(currentUser, onNavigate)
                Screen.PROFILE -> ProfileScreen(currentUser, onNavigate)
                Screen.ADMIN_USERS -> AdminUsersScreen(currentUser, onNavigate)
                else -> {}
            }
        }
    }
}

@Composable
fun BottomNavigationBar(
    currentScreen: Screen,
    currentUser: User?,
    onNavigate: (Screen) -> Unit
) {
    NavigationBar(
        containerColor = Color.White,
        tonalElevation = 8.dp
    ) {
        NavigationBarItem(
            selected = currentScreen == Screen.HOME,
            onClick = { onNavigate(Screen.HOME) },
            icon = { Icon(Icons.Default.Home, contentDescription = "Trang chủ") },
            label = { Text("Trang chủ") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Color(0xFF3B82F6),
                selectedTextColor = Color(0xFF3B82F6),
                indicatorColor = Color(0xFFDCEEFB)
            )
        )

        NavigationBarItem(
            selected = currentScreen == Screen.HISTORY,
            onClick = { onNavigate(Screen.HISTORY) },
            icon = { Icon(Icons.Default.History, contentDescription = "Lịch sử") },
            label = { Text("Lịch sử") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Color(0xFF3B82F6),
                selectedTextColor = Color(0xFF3B82F6),
                indicatorColor = Color(0xFFDCEEFB)
            )
        )

        if (currentUser?.isAdmin == true) {
            NavigationBarItem(
                selected = currentScreen == Screen.ADMIN_USERS,
                onClick = { onNavigate(Screen.ADMIN_USERS) },
                icon = { Icon(Icons.Default.Group, contentDescription = "Quản lý") },
                label = { Text("Quản lý") },
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = Color(0xFF3B82F6),
                    selectedTextColor = Color(0xFF3B82F6),
                    indicatorColor = Color(0xFFDCEEFB)
                )
            )
        }

        NavigationBarItem(
            selected = currentScreen == Screen.PROFILE,
            onClick = { onNavigate(Screen.PROFILE) },
            icon = { Icon(Icons.Default.Person, contentDescription = "Tài khoản") },
            label = { Text("Tài khoản") },
            colors = NavigationBarItemDefaults.colors(
                selectedIconColor = Color(0xFF3B82F6),
                selectedTextColor = Color(0xFF3B82F6),
                indicatorColor = Color(0xFFDCEEFB)
            )
        )
    }
}

@Composable
fun LoginScreen(
    onNavigate: (Screen) -> Unit,
    onUserLoaded: (User) -> Unit
) {
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFFEFF6FF), Color(0xFFF5F3FF))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Favorite,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(32.dp)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("Health Tracker", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Đăng nhập để tiếp tục", fontSize = 14.sp, color = Color(0xFF6B7280),
                    modifier = Modifier.padding(top = 8.dp))

                Spacer(modifier = Modifier.height(32.dp))

                OutlinedTextField(
                    value = email,
                    onValueChange = {
                        email = it
                        errorMessage = "" // Xóa lỗi khi người dùng nhập
                    },
                    label = { Text("Email") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true,
                    enabled = !isLoading,
                    isError = errorMessage.isNotEmpty()
                )

                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorMessage = "" // Xóa lỗi khi người dùng nhập
                    },
                    label = { Text("Mật khẩu") },
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (passwordVisible)
                        VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                if (passwordVisible) Icons.Default.Visibility
                                else Icons.Default.VisibilityOff,
                                contentDescription = null
                            )
                        }
                    },
                    singleLine = true,
                    enabled = !isLoading,
                    isError = errorMessage.isNotEmpty()
                )

                if (errorMessage.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFFEE2E2)
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                errorMessage,
                                color = Color(0xFFEF4444),
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = {
                        // Validate input
                        when {
                            email.isBlank() -> {
                                errorMessage = "Vui lòng nhập email"
                                return@Button
                            }
                            password.isBlank() -> {
                                errorMessage = "Vui lòng nhập mật khẩu"
                                return@Button
                            }
                            !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches() -> {
                                errorMessage = "Email không hợp lệ"
                                return@Button
                            }
                        }

                        isLoading = true
                        errorMessage = ""

                        scope.launch {
                            try {
                                // Đăng nhập với Firebase
                                val result = FirebaseHelper.auth
                                    .signInWithEmailAndPassword(email.trim(), password)
                                    .await()

                                val userId = result.user?.uid
                                if (userId != null) {
                                    // Lấy thông tin user từ Firestore
                                    val user = FirebaseHelper.getUser(userId)

                                    if (user != null) {
                                        // Cập nhật thời gian online
                                        FirebaseHelper.updateUserOnline(userId)

                                        // Load user và chuyển sang Home
                                        onUserLoaded(user)
                                        onNavigate(Screen.HOME)
                                    } else {
                                        errorMessage = "Không tìm thấy thông tin người dùng"
                                        isLoading = false
                                    }
                                } else {
                                    errorMessage = "Đăng nhập thất bại"
                                    isLoading = false
                                }
                            } catch (e: com.google.firebase.auth.FirebaseAuthInvalidCredentialsException) {
                                errorMessage = "Email hoặc mật khẩu không đúng"
                                isLoading = false
                            } catch (e: com.google.firebase.auth.FirebaseAuthInvalidUserException) {
                                errorMessage = "Tài khoản này chưa được đăng ký"
                                isLoading = false
                            } catch (e: Exception) {
                                errorMessage = when {
                                    e.message?.contains("network", ignoreCase = true) == true ->
                                        "Lỗi kết nối mạng"
                                    else -> "Đăng nhập thất bại. Vui lòng thử lại"
                                }
                                isLoading = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(12.dp),
                    enabled = !isLoading
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = Color.White
                        )
                    } else {
                        Text("Đăng nhập", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                TextButton(
                    onClick = { onNavigate(Screen.REGISTER) },
                    enabled = !isLoading
                ) {
                    Text("Chưa có tài khoản? Đăng ký ngay", color = Color(0xFF3B82F6))
                }
            }
        }
    }
}

@Composable
fun RegisterScreen(
    onNavigate: (Screen) -> Unit,
    onUserLoaded: (User) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordVisible by remember { mutableStateOf(false) }
    var confirmPasswordVisible by remember { mutableStateOf(false) }
    var errorMessage by remember { mutableStateOf("") }
    var successMessage by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    colors = listOf(Color(0xFFEFF6FF), Color(0xFFF5F3FF))
                )
            ),
        contentAlignment = Alignment.Center
    ) {
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp)
                .verticalScroll(rememberScrollState()),
            shape = RoundedCornerShape(24.dp),
            colors = CardDefaults.cardColors(containerColor = Color.White)
        ) {
            Column(
                modifier = Modifier.padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(
                            Brush.horizontalGradient(
                                colors = listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6))
                            )
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Favorite, contentDescription = null,
                        tint = Color.White, modifier = Modifier.size(32.dp))
                }

                Spacer(modifier = Modifier.height(16.dp))
                Text("Đăng ký", fontSize = 28.sp, fontWeight = FontWeight.Bold)
                Text("Tạo tài khoản mới", fontSize = 14.sp, color = Color(0xFF6B7280))

                Spacer(modifier = Modifier.height(32.dp))

                OutlinedTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        errorMessage = ""
                    },
                    label = { Text("Họ và tên") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
                    isError = errorMessage.contains("tên", ignoreCase = true)
                )
                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = email,
                    onValueChange = {
                        email = it
                        errorMessage = ""
                    },
                    label = { Text("Email") },
                    modifier = Modifier.fillMaxWidth(),
                    enabled = !isLoading,
                    isError = errorMessage.contains("email", ignoreCase = true)
                )
                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = password,
                    onValueChange = {
                        password = it
                        errorMessage = ""
                    },
                    label = { Text("Mật khẩu") },
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (passwordVisible)
                        VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { passwordVisible = !passwordVisible }) {
                            Icon(
                                if (passwordVisible) Icons.Default.Visibility
                                else Icons.Default.VisibilityOff,
                                contentDescription = null
                            )
                        }
                    },
                    enabled = !isLoading,
                    isError = errorMessage.contains("mật khẩu", ignoreCase = true)
                )
                Spacer(modifier = Modifier.height(16.dp))

                OutlinedTextField(
                    value = confirmPassword,
                    onValueChange = {
                        confirmPassword = it
                        errorMessage = ""
                    },
                    label = { Text("Xác nhận mật khẩu") },
                    modifier = Modifier.fillMaxWidth(),
                    visualTransformation = if (confirmPasswordVisible)
                        VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = {
                        IconButton(onClick = { confirmPasswordVisible = !confirmPasswordVisible }) {
                            Icon(
                                if (confirmPasswordVisible) Icons.Default.Visibility
                                else Icons.Default.VisibilityOff,
                                contentDescription = null
                            )
                        }
                    },
                    enabled = !isLoading,
                    isError = errorMessage.contains("xác nhận", ignoreCase = true)
                )

                if (errorMessage.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFFEE2E2)
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = Color(0xFFEF4444),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                errorMessage,
                                color = Color(0xFFEF4444),
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                if (successMessage.isNotEmpty()) {
                    Spacer(modifier = Modifier.height(12.dp))
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFD1FAE5)
                        ),
                        shape = RoundedCornerShape(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                Icons.Default.CheckCircle,
                                contentDescription = null,
                                tint = Color(0xFF10B981),
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                successMessage,
                                color = Color(0xFF10B981),
                                fontSize = 13.sp
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                Button(
                    onClick = {
                        // Validate input
                        when {
                            name.isBlank() -> {
                                errorMessage = "Vui lòng nhập họ và tên"
                                return@Button
                            }
                            email.isBlank() -> {
                                errorMessage = "Vui lòng nhập email"
                                return@Button
                            }
                            !android.util.Patterns.EMAIL_ADDRESS.matcher(email).matches() -> {
                                errorMessage = "Email không hợp lệ"
                                return@Button
                            }
                            password.isBlank() -> {
                                errorMessage = "Vui lòng nhập mật khẩu"
                                return@Button
                            }
                            password.length < 6 -> {
                                errorMessage = "Mật khẩu phải có ít nhất 6 ký tự"
                                return@Button
                            }
                            confirmPassword.isBlank() -> {
                                errorMessage = "Vui lòng xác nhận mật khẩu"
                                return@Button
                            }
                            password != confirmPassword -> {
                                errorMessage = "Mật khẩu xác nhận không khớp"
                                return@Button
                            }
                        }

                        isLoading = true
                        errorMessage = ""
                        successMessage = ""

                        scope.launch {
                            try {
                                // Tạo tài khoản mới trực tiếp (bỏ kiểm tra email tồn tại)
                                val result = FirebaseHelper.auth
                                    .createUserWithEmailAndPassword(email.trim(), password)
                                    .await()

                                val userId = result.user?.uid
                                if (userId != null) {
                                    // Tạo user object
                                    val user = User(
                                        uid = userId,
                                        name = name.trim(),
                                        email = email.trim(),
                                        isAdmin = false,
                                        lastOnline = Date(),
                                        createdAt = Date()
                                    )

                                    // Lưu vào Firestore
                                    try {
                                        FirebaseHelper.saveUser(user)

                                        // Hiển thị thông báo thành công
                                        successMessage = "Đăng ký thành công! Đang chuyển sang đăng nhập..."

                                        // Đăng xuất để người dùng phải đăng nhập lại
                                        FirebaseHelper.auth.signOut()

                                        // Chờ 1.5 giây rồi chuyển sang màn hình đăng nhập
                                        delay(1500)
                                        isLoading = false
                                        onNavigate(Screen.LOGIN)
                                    } catch (firestoreError: Exception) {
                                        errorMessage = "Lỗi lưu thông tin: ${firestoreError.message}"
                                        isLoading = false
                                        // Xóa user khỏi Authentication nếu lưu Firestore thất bại
                                        result.user?.delete()?.await()
                                    }
                                } else {
                                    errorMessage = "Đăng ký thất bại. Vui lòng thử lại"
                                    isLoading = false
                                }
                            } catch (e: com.google.firebase.auth.FirebaseAuthUserCollisionException) {
                                errorMessage = "Email này đã được đăng ký"
                                isLoading = false
                            } catch (e: com.google.firebase.auth.FirebaseAuthWeakPasswordException) {
                                errorMessage = "Mật khẩu quá yếu. Vui lòng chọn mật khẩu mạnh hơn"
                                isLoading = false
                            } catch (e: com.google.firebase.auth.FirebaseAuthInvalidCredentialsException) {
                                errorMessage = "Email không hợp lệ"
                                isLoading = false
                            } catch (e: Exception) {
                                errorMessage = "Đăng ký thất bại: ${e.message}"
                                isLoading = false
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth().height(56.dp),
                    shape = RoundedCornerShape(12.dp),
                    enabled = !isLoading
                ) {
                    if (isLoading) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(24.dp),
                            color = Color.White
                        )
                    } else {
                        Text("Đăng ký", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    }
                }

                Spacer(modifier = Modifier.height(16.dp))

                TextButton(
                    onClick = { onNavigate(Screen.LOGIN) },
                    enabled = !isLoading
                ) {
                    Text("Đã có tài khoản? Đăng nhập", color = Color(0xFF3B82F6))
                }
            }
        }
    }
}
@OptIn(ExperimentalAnimationApi::class)
@Composable
fun HomeScreen(currentUser: User?, onNavigate: (Screen) -> Unit) {
    val healthTips = listOf(
        "💡 Uống đủ 2 lít nước mỗi ngày",
        "💡 Ngủ đủ 7-8 tiếng mỗi đêm",
        "💡 Tập thể dục ít nhất 30 phút mỗi ngày",
        "💡 Ăn nhiều rau xanh và trái cây",
        "💡 Giảm stress bằng thiền định",
        "💡 Tránh thức khuya quá 11 giờ đêm"
    )

    var currentTipIndex by remember { mutableStateOf(0) }

    LaunchedEffect(Unit) {
        while (true) {
            delay(5000)
            currentTipIndex = (currentTipIndex + 1) % healthTips.size
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF9FAFB))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6))
                    ),
                    shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
                )
                .padding(24.dp)
        ) {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("Xin chào, ${currentUser?.name ?: "Người dùng"}!",
                            fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Color.White)
                        Text("Hôm nay bạn thế nào?", fontSize = 14.sp, color = Color(0xFFBFDBFE))
                    }
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(Color.White)
                            .clickable { onNavigate(Screen.PROFILE) },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Default.Person, contentDescription = null,
                            tint = Color(0xFF3B82F6))
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                AnimatedContent(
                    targetState = currentTipIndex,
                    transitionSpec = {
                        fadeIn() + slideInVertically() with fadeOut() + slideOutVertically()
                    },
                    label = "health_tip"
                ) { index ->
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = Color.White.copy(alpha = 0.2f)
                        )
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("Mẹo sức khỏe hôm nay", fontSize = 12.sp, color = Color.White)
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(healthTips[index], fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold, color = Color.White)
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
        ) {
            Text("Dịch vụ đo lường", fontSize = 18.sp, fontWeight = FontWeight.Bold)

            Spacer(modifier = Modifier.height(16.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ServiceCard(
                    title = "SPO2",
                    subtitle = "Nồng độ oxy",
                    icon = Icons.Default.WaterDrop,
                    colors = listOf(Color(0xFFDCEEFB), Color(0xFFBFDBFE)),
                    iconColor = Color(0xFF3B82F6),
                    modifier = Modifier.weight(1f)
                ) { onNavigate(Screen.SPO2) }

                ServiceCard(
                    title = "ECG",
                    subtitle = "Điện tâm đồ",
                    icon = Icons.Default.Monitor,
                    colors = listOf(Color(0xFFFEE2E2), Color(0xFFFECACA)),
                    iconColor = Color(0xFFEF4444),
                    modifier = Modifier.weight(1f)
                ) { onNavigate(Screen.ECG) }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                ServiceCard(
                    title = "EEG",
                    subtitle = "Não điện đồ",
                    icon = Icons.Default.Psychology,
                    colors = listOf(Color(0xFFF3E8FF), Color(0xFFE9D5FF)),
                    iconColor = Color(0xFF8B5CF6),
                    modifier = Modifier.weight(1f)
                ) { onNavigate(Screen.EEG) }

                ServiceCard(
                    title = "Nhiệt độ",
                    subtitle = "Đo nhiệt độ",
                    icon = Icons.Default.Thermostat,
                    colors = listOf(Color(0xFFFED7AA), Color(0xFFFDBA74)),
                    iconColor = Color(0xFFF97316),
                    modifier = Modifier.weight(1f)
                ) { onNavigate(Screen.TEMPERATURE) }
            }
        }
    }
}

@Composable
fun ServiceCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    colors: List<Color>,
    iconColor: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Card(
        modifier = modifier
            .aspectRatio(1f)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = colors[0])
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(16.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(iconColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = Color.White,
                    modifier = Modifier.size(24.dp))
            }

            Spacer(modifier = Modifier.weight(1f))

            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Text(subtitle, fontSize = 12.sp, color = Color(0xFF6B7280))
        }
    }
}

@Composable
fun HistoryScreen(currentUser: User?, onNavigate: (Screen) -> Unit) {
    var measurements by remember { mutableStateOf<List<MeasurementRecord>>(emptyList()) }
    var isLoading by remember { mutableStateOf(true) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(currentUser?.uid) {
        if (currentUser != null) {
            isLoading = true
            measurements = FirebaseHelper.getUserMeasurements(currentUser.uid)
            isLoading = false
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF9FAFB))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6))
                    ),
                    shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
                )
                .padding(24.dp)
        ) {
            Column {
                Text("Lịch sử phân tích", fontSize = 24.sp, fontWeight = FontWeight.Bold,
                    color = Color.White)
                Text("Tổng số: ${measurements.size} bản ghi",
                    fontSize = 14.sp, color = Color(0xFFBFDBFE))
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else if (measurements.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(
                        Icons.Default.History,
                        contentDescription = null,
                        modifier = Modifier.size(64.dp),
                        tint = Color(0xFF9CA3AF)
                    )
                    Spacer(modifier = Modifier.height(16.dp))
                    Text("Chưa có lịch sử phân tích", fontSize = 16.sp, color = Color(0xFF6B7280))
                }
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                measurements.forEach { record ->
                    MeasurementHistoryCard(
                        record = record,
                        isAdmin = false,
                        showAdminComment = record.adminComment.isNotEmpty()
                    )
                }
            }
        }
    }
}

@Composable
fun MeasurementHistoryCard(
    record: MeasurementRecord,
    isAdmin: Boolean,
    showAdminComment: Boolean = true,
    onEditClick: (() -> Unit)? = null,
    isEditing: Boolean = false,
    adminComment: String = "",
    onAdminCommentChange: ((String) -> Unit)? = null,
    onSaveComment: (() -> Unit)? = null
) {
    val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .size(48.dp)
                            .clip(CircleShape)
                            .background(
                                when (record.type) {
                                    "EEG" -> Color(0xFFF3E8FF)
                                    "ECG" -> Color(0xFFFEE2E2)
                                    "SPO2" -> Color(0xFFCFFAFE)
                                    "Nhiệt độ" -> Color(0xFFFED7AA)
                                    else -> Color(0xFFE5E7EB)
                                }
                            ),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            when (record.type) {
                                "EEG" -> Icons.Default.Psychology
                                "ECG" -> Icons.Default.Monitor
                                "SPO2" -> Icons.Default.WaterDrop
                                "Nhiệt độ" -> Icons.Default.Thermostat
                                else -> Icons.Default.Analytics
                            },
                            contentDescription = null,
                            tint = when (record.type) {
                                "EEG" -> Color(0xFF8B5CF6)
                                "ECG" -> Color(0xFFEF4444)
                                "SPO2" -> Color(0xFF06B6D4)
                                "Nhiệt độ" -> Color(0xFFF59E0B)
                                else -> Color(0xFF6B7280)
                            }
                        )
                    }
                    Spacer(modifier = Modifier.width(12.dp))
                    Column {
                        Text(record.type, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                        Text(dateFormat.format(record.date), fontSize = 12.sp,
                            color = Color(0xFF6B7280))
                    }
                }

                if (isAdmin && onEditClick != null) {
                    IconButton(onClick = onEditClick) {
                        Icon(
                            if (isEditing) Icons.Default.Close else Icons.Default.Edit,
                            contentDescription = null,
                            tint = Color(0xFF3B82F6)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(containerColor = Color(0xFFF9FAFB)),
                shape = RoundedCornerShape(8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Kết quả:", fontSize = 14.sp, color = Color(0xFF6B7280))
                    Text(record.value, fontSize = 14.sp, fontWeight = FontWeight.Bold)
                }
            }

            if (record.notes.isNotEmpty()) {
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFF9FAFB)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Ghi chú:", fontSize = 12.sp, color = Color(0xFF6B7280))
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(record.notes, fontSize = 14.sp)
                    }
                }
            }

            if ((showAdminComment && record.adminComment.isNotEmpty()) || isEditing) {
                Spacer(modifier = Modifier.height(8.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFDCEEFB)),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Default.AdminPanelSettings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = Color(0xFF3B82F6)
                            )
                            Text(
                                "Nhận xét của quản trị viên:",
                                fontSize = 12.sp,
                                color = Color(0xFF3B82F6),
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))

                        if (isEditing && onAdminCommentChange != null && onSaveComment != null) {
                            OutlinedTextField(
                                value = adminComment,
                                onValueChange = onAdminCommentChange,
                                modifier = Modifier.fillMaxWidth(),
                                placeholder = { Text("Nhập nhận xét...") },
                                minLines = 3
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Button(
                                onClick = onSaveComment,
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = Color(0xFF3B82F6)
                                )
                            ) {
                                Text("Lưu nhận xét")
                            }
                        } else {
                            Text(record.adminComment, fontSize = 14.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileScreen(currentUser: User?, onNavigate: (Screen) -> Unit) {
    var measurements by remember { mutableStateOf<List<MeasurementRecord>>(emptyList()) }
    var isEditing by remember { mutableStateOf(false) }
    var editedName by remember { mutableStateOf(currentUser?.name ?: "") }
    var isLoading by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(currentUser?.uid) {
        if (currentUser != null) {
            measurements = FirebaseHelper.getUserMeasurements(currentUser.uid)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF9FAFB))
            .verticalScroll(rememberScrollState())
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6))
                    ),
                    shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
                )
                .padding(24.dp)
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(80.dp)
                        .clip(CircleShape)
                        .background(Color.White),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Default.Person,
                        contentDescription = null,
                        modifier = Modifier.size(40.dp),
                        tint = Color(0xFF3B82F6)
                    )
                }

                Spacer(modifier = Modifier.height(16.dp))

                Text(
                    currentUser?.name ?: "Người dùng",
                    fontSize = 24.sp,
                    fontWeight = FontWeight.Bold,
                    color = Color.White
                )

                Text(
                    currentUser?.email ?: "",
                    fontSize = 14.sp,
                    color = Color(0xFFBFDBFE)
                )

                if (currentUser?.isAdmin == true) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Card(
                        colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)),
                        shape = RoundedCornerShape(20.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            Icon(
                                Icons.Default.AdminPanelSettings,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = Color(0xFFF59E0B)
                            )
                            Text(
                                "Quản trị viên",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF59E0B)
                            )
                        }
                    }
                }
            }
        }

        Column(
            modifier = Modifier.padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "Thông tin tài khoản",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )
                IconButton(onClick = { isEditing = !isEditing }) {
                    Icon(
                        if (isEditing) Icons.Default.Close else Icons.Default.Edit,
                        contentDescription = null,
                        tint = Color(0xFF3B82F6)
                    )
                }
            }

            if (isEditing) {
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    colors = CardDefaults.cardColors(containerColor = Color.White)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Chỉnh sửa tên", fontSize = 14.sp,
                            color = Color(0xFF6B7280))
                        Spacer(modifier = Modifier.height(8.dp))
                        OutlinedTextField(
                            value = editedName,
                            onValueChange = { editedName = it },
                            modifier = Modifier.fillMaxWidth(),
                            label = { Text("Họ và tên") }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                isLoading = true
                                scope.launch {
                                    try {
                                        FirebaseHelper.firestore.collection("users")
                                            .document(currentUser?.uid ?: "")
                                            .update("name", editedName).await()
                                        isEditing = false
                                    } catch (e: Exception) {
                                        // Handle error
                                    }
                                    isLoading = false
                                }
                            },
                            modifier = Modifier.fillMaxWidth(),
                            enabled = !isLoading
                        ) {
                            if (isLoading) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(20.dp),
                                    color = Color.White
                                )
                            } else {
                                Text("Lưu thay đổi")
                            }
                        }
                    }
                }
            } else {
                ProfileInfoCard(
                    icon = Icons.Default.Person,
                    label = "Họ và tên",
                    value = currentUser?.name ?: "",
                    iconColor = Color(0xFF8B5CF6)
                )
            }

            ProfileInfoCard(
                icon = Icons.Default.Email,
                label = "Email",
                value = currentUser?.email ?: "",
                iconColor = Color(0xFF3B82F6)
            )

            ProfileInfoCard(
                icon = Icons.Default.Shield,
                label = "Quyền hạn",
                value = if (currentUser?.isAdmin == true) "Quản trị viên" else "Người dùng",
                iconColor = Color(0xFF10B981)
            )

            if (currentUser?.isAdmin != true) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    "Thống kê",
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatCard(
                        icon = Icons.Default.Analytics,
                        label = "Tổng phân tích",
                        value = "${measurements.size}",
                        color = Color(0xFF3B82F6),
                        modifier = Modifier.weight(1f)
                    )

                    StatCard(
                        icon = Icons.Default.History,
                        label = "Lần gần nhất",
                        value = if (measurements.isNotEmpty()) {
                            SimpleDateFormat("dd/MM", Locale.getDefault())
                                .format(measurements.first().date)
                        } else "--",
                        color = Color(0xFF8B5CF6),
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            Button(
                onClick = {
                    FirebaseHelper.auth.signOut()
                    onNavigate(Screen.LOGIN)
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp),
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Color(0xFFEF4444))
            ) {
                Icon(Icons.Default.Logout, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text("Đăng xuất", fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
fun AdminUsersScreen(currentUser: User?, onNavigate: (Screen) -> Unit) {
    var users by remember { mutableStateOf<List<User>>(emptyList()) }
    var stats by remember { mutableStateOf<AdminStats?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var showRevokeDialog by remember { mutableStateOf(false) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        isLoading = true
        users = FirebaseHelper.getAllUsers()
        if (currentUser != null) {
            stats = FirebaseHelper.getAdminStats(currentUser.uid)
        }
        isLoading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF9FAFB))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6))
                    ),
                    shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
                )
                .padding(24.dp)
        ) {
            Column {
                Text("Quản lý người dùng", fontSize = 24.sp,
                    fontWeight = FontWeight.Bold, color = Color.White)
                Text("Tổng số: ${users.size} tài khoản",
                    fontSize = 14.sp, color = Color(0xFFBFDBFE))
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                // Dashboard
                Text("Dashboard", fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatCard(
                        icon = Icons.Default.Comment,
                        label = "Đã nhận xét",
                        value = "${stats?.totalComments ?: 0}",
                        color = Color(0xFF10B981),
                        modifier = Modifier.weight(1f)
                    )

                    StatCard(
                        icon = Icons.Default.AccessTime,
                        label = "Online gần đây",
                        value = if (stats?.lastOnline != null) {
                            SimpleDateFormat("HH:mm", Locale.getDefault())
                                .format(stats!!.lastOnline)
                        } else "--",
                        color = Color(0xFF3B82F6),
                        modifier = Modifier.weight(1f)
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))

                StatCard(
                    icon = Icons.Default.Schedule,
                    label = "Nhận xét gần đây",
                    value = if (stats?.lastCommentDate != null) {
                        SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())
                            .format(stats!!.lastCommentDate!!)
                    } else "Chưa có",
                    color = Color(0xFF8B5CF6),
                    modifier = Modifier.fillMaxWidth()
                )

                Spacer(modifier = Modifier.height(24.dp))

                // Revoke admin button
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFFEF3C7)),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                Icons.Default.Warning,
                                contentDescription = null,
                                tint = Color(0xFFF59E0B)
                            )
                            Text(
                                "Phế truất quyền Admin",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF59E0B)
                            )
                        }
                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            "Bạn có thể tự phế truất quyền quản trị viên của mình",
                            fontSize = 14.sp,
                            color = Color(0xFF92400E)
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { showRevokeDialog = true },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFFF59E0B)
                            ),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("Phế truất quyền")
                        }
                    }
                }

                Spacer(modifier = Modifier.height(24.dp))

                // User list
                Text("Danh sách người dùng", fontSize = 18.sp,
                    fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(12.dp))

                users.forEach { user ->
                    UserCard(
                        user = user,
                        currentUserId = currentUser?.uid ?: "",
                        onUserClick = {
                            // Navigate to user detail
                            onNavigate(Screen.ADMIN_USER_DETAIL)
                        },
                        onToggleAdmin = { userId, makeAdmin ->
                            scope.launch {
                                try {
                                    FirebaseHelper.updateUserRole(userId, makeAdmin)
                                    users = FirebaseHelper.getAllUsers()
                                } catch (e: Exception) {
                                    // Handle error
                                }
                            }
                        }
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }
        }
    }

    if (showRevokeDialog) {
        AlertDialog(
            onDismissRequest = { showRevokeDialog = false },
            icon = { Icon(Icons.Default.Warning, contentDescription = null) },
            title = { Text("Xác nhận phế truất") },
            text = { Text("Bạn có chắc chắn muốn phế truất quyền quản trị viên của mình? Hành động này không thể hoàn tác.") },
            confirmButton = {
                Button(
                    onClick = {
                        scope.launch {
                            try {
                                FirebaseHelper.updateUserRole(currentUser?.uid ?: "", false)
                                FirebaseHelper.auth.signOut()
                                onNavigate(Screen.LOGIN)
                            } catch (e: Exception) {
                                // Handle error
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color(0xFFEF4444)
                    )
                ) {
                    Text("Xác nhận")
                }
            },
            dismissButton = {
                TextButton(onClick = { showRevokeDialog = false }) {
                    Text("Hủy")
                }
            }
        )
    }
}

@Composable
fun UserCard(
    user: User,
    currentUserId: String,
    onUserClick: (String) -> Unit,
    onToggleAdmin: (String, Boolean) -> Unit
) {
    val dateFormat = SimpleDateFormat("dd/MM/yyyy HH:mm", Locale.getDefault())

    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable { onUserClick(user.uid) },
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF3B82F6).copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Default.Person,
                    contentDescription = null,
                    tint = Color(0xFF3B82F6)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(user.name, fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    if (user.isAdmin) {
                        Spacer(modifier = Modifier.width(8.dp))
                        Card(
                            colors = CardDefaults.cardColors(
                                containerColor = Color(0xFFFEF3C7)
                            ),
                            shape = RoundedCornerShape(4.dp)
                        ) {
                            Text(
                                "Admin",
                                fontSize = 10.sp,
                                fontWeight = FontWeight.Bold,
                                color = Color(0xFFF59E0B),
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                }
                Text(user.email, fontSize = 12.sp, color = Color(0xFF6B7280))
                Text(
                    "Online: ${dateFormat.format(user.lastOnline)}",
                    fontSize = 10.sp,
                    color = Color(0xFF9CA3AF)
                )
            }

            if (user.uid != currentUserId) {
                Switch(
                    checked = user.isAdmin,
                    onCheckedChange = { onToggleAdmin(user.uid, it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = Color(0xFF10B981)
                    )
                )
            }
        }
    }
}

@Composable
fun AdminUserDetailScreen(
    userId: String,
    currentUser: User?,
    onNavigate: (Screen) -> Unit
) {
    var user by remember { mutableStateOf<User?>(null) }
    var measurements by remember { mutableStateOf<List<MeasurementRecord>>(emptyList()) }
    var editingRecordId by remember { mutableStateOf<String?>(null) }
    var adminComment by remember { mutableStateOf("") }
    var isLoading by remember { mutableStateOf(true) }

    val scope = rememberCoroutineScope()

    LaunchedEffect(userId) {
        isLoading = true
        user = FirebaseHelper.getUser(userId)
        measurements = FirebaseHelper.getUserMeasurements(userId)
        isLoading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF9FAFB))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(
                        colors = listOf(Color(0xFF3B82F6), Color(0xFF8B5CF6))
                    ),
                    shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
                )
                .padding(24.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { onNavigate(Screen.ADMIN_USERS) }) {
                        Icon(Icons.Default.ArrowBack, contentDescription = null,
                            tint = Color.White)
                    }
                    Spacer(modifier = Modifier.width(8.dp))
                    Column {
                        Text(user?.name ?: "Người dùng", fontSize = 20.sp,
                            fontWeight = FontWeight.Bold, color = Color.White)
                        Text(user?.email ?: "", fontSize = 14.sp,
                            color = Color(0xFFBFDBFE))
                    }
                }
            }
        }

        if (isLoading) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center
            ) {
                CircularProgressIndicator()
            }
        } else {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(24.dp)
            ) {
                Text("Lịch sử phân tích (${measurements.size})",
                    fontSize = 18.sp, fontWeight = FontWeight.Bold)
                Spacer(modifier = Modifier.height(16.dp))

                if (measurements.isEmpty()) {
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        colors = CardDefaults.cardColors(
                            containerColor = Color(0xFFF9FAFB)
                        )
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(48.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Icon(
                                    Icons.Default.HistoryToggleOff,
                                    contentDescription = null,
                                    modifier = Modifier.size(48.dp),
                                    tint = Color(0xFF9CA3AF)
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Text(
                                    "Người dùng chưa có lịch sử phân tích",
                                    fontSize = 14.sp,
                                    color = Color(0xFF6B7280)
                                )
                            }
                        }
                    }
                } else {
                    measurements.forEach { record ->
                        MeasurementHistoryCard(
                            record = record,
                            isAdmin = true,
                            showAdminComment = true,
                            onEditClick = {
                                editingRecordId = if (editingRecordId == record.id) null else record.id
                                adminComment = record.adminComment
                            },
                            isEditing = editingRecordId == record.id,
                            adminComment = adminComment,
                            onAdminCommentChange = { adminComment = it },
                            onSaveComment = {
                                scope.launch {
                                    try {
                                        FirebaseHelper.updateMeasurementComment(
                                            record.id,
                                            adminComment,
                                            currentUser?.uid ?: ""
                                        )
                                        measurements = FirebaseHelper.getUserMeasurements(userId)
                                        editingRecordId = null
                                    } catch (e: Exception) {
                                        // Handle error
                                    }
                                }
                            }
                        )
                        Spacer(modifier = Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
fun ProfileInfoCard(
    icon: ImageVector,
    label: String,
    value: String,
    iconColor: Color
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = Color.White)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(iconColor.copy(alpha = 0.1f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = iconColor,
                    modifier = Modifier.size(20.dp)
                )
            }

            Spacer(modifier = Modifier.width(12.dp))

            Column {
                Text(label, fontSize = 12.sp, color = Color(0xFF6B7280))
                Text(value, fontSize = 16.sp, fontWeight = FontWeight.Medium)
            }
        }
    }
}

@Composable
fun StatCard(
    icon: ImageVector,
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    Card(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        colors = CardDefaults.cardColors(containerColor = color.copy(alpha = 0.1f))
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(8.dp))
            Text(
                value,
                fontSize = 24.sp,
                fontWeight = FontWeight.Bold,
                color = color
            )
            Text(label, fontSize = 12.sp, color = Color(0xFF6B7280))
        }
    }
}

@Composable
fun EEGScreen(currentUser: User?, onNavigate: (Screen) -> Unit) {
    var alpha by remember { mutableStateOf(0) }
    var beta by remember { mutableStateOf(0) }
    var theta by remember { mutableStateOf(0) }
    var delta by remember { mutableStateOf(0) }
    var gamma by remember { mutableStateOf(0) }
    var notes by remember { mutableStateOf("") }

    val scope = rememberCoroutineScope()

    fun startMeasurement() {
        scope.launch {
            delay(1000)
            alpha = (0..100).random()
            beta = (0..100).random()
            theta = (0..100).random()
            delta = (0..100).random()
            gamma = (0..100).random()
        }
    }

    fun saveRecord() {
        val result = "Alpha: $alpha%, Beta: $beta%, Theta: $theta%, Delta: $delta%, Gamma: $gamma%"
        scope.launch {
            val record = MeasurementRecord(
                userId = currentUser?.uid ?: "",
                type = "EEG",
                date = Date(),
                value = result,
                notes = notes
            )
            FirebaseHelper.saveMeasurement(record)
        }
    }

    MeasurementScreen(
        title = "Đo não điện đồ (EEG)",
        gradientColors = listOf(Color(0xFF8B5CF6), Color(0xFF7C3AED)),
        onNavigate = onNavigate,
        notes = notes,
        onNotesChange = { notes = it },
        onStartMeasurement = { startMeasurement() },
        onSave = { saveRecord() },
        canSave = alpha > 0
    ) {
        Column {
            Text("Biểu đồ các chỉ số", fontSize = 18.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(bottom = 16.dp))

            WaveIndicator("Alpha (8-13 Hz)", alpha, Color(0xFF3B82F6))
            Spacer(modifier = Modifier.height(12.dp))
            WaveIndicator("Beta (13-30 Hz)", beta, Color(0xFF10B981))
            Spacer(modifier = Modifier.height(12.dp))
            WaveIndicator("Theta (4-8 Hz)", theta, Color(0xFFF59E0B))
            Spacer(modifier = Modifier.height(12.dp))
            WaveIndicator("Delta (0.5-4 Hz)", delta, Color(0xFF8B5CF6))
            Spacer(modifier = Modifier.height(12.dp))
            WaveIndicator("Gamma (30+ Hz)", gamma, Color(0xFFEF4444))

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFDCEEFB))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Chỉ số sinh trưởng", fontSize = 12.sp, color = Color(0xFF6B7280))
                        Text("${alpha + beta}", fontSize = 24.sp,
                            fontWeight = FontWeight.Bold, color = Color(0xFF3B82F6))
                    }
                }

                Card(
                    modifier = Modifier.weight(1f),
                    colors = CardDefaults.cardColors(containerColor = Color(0xFFD1FAE5))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text("Chỉ số đo thông", fontSize = 12.sp, color = Color(0xFF6B7280))
                        Text("${theta + delta}", fontSize = 24.sp,
                            fontWeight = FontWeight.Bold, color = Color(0xFF10B981))
                    }
                }
            }
        }
    }
}

@Composable
fun WaveIndicator(label: String, value: Int, color: Color) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(label, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text("$value%", fontSize = 14.sp, fontWeight = FontWeight.Bold, color = color)
        }
        Spacer(modifier = Modifier.height(4.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Color(0xFFE5E7EB))
        ) {
            Box(
                modifier = Modifier
                    .fillMaxHeight()
                    .fillMaxWidth(value / 100f)
                    .background(color)
            )
        }
    }
}

@Composable
fun ECGScreen(currentUser: User?, onNavigate: (Screen) -> Unit) {
    var heartRate by remember { mutableStateOf(0) }
    var measuring by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }

    val scope = rememberCoroutineScope()

    fun startMeasurement() {
        measuring = true
        scope.launch {
            delay(3000)
            heartRate = (60..100).random()
            measuring = false
        }
    }

    fun saveRecord() {
        scope.launch {
            val record = MeasurementRecord(
                userId = currentUser?.uid ?: "",
                type = "ECG",
                date = Date(),
                value = "$heartRate bpm",
                notes = notes
            )
            FirebaseHelper.saveMeasurement(record)
        }
    }

    MeasurementScreen(
        title = "Điện tâm đồ (ECG)",
        gradientColors = listOf(Color(0xFF6366F1), Color(0xFF3B82F6)),
        onNavigate = onNavigate,
        notes = notes,
        onNotesChange = { notes = it },
        onStartMeasurement = { startMeasurement() },
        onSave = { saveRecord() },
        canSave = heartRate > 0,
        measuring = measuring
    ) {
        ResultDisplay(
            value = if (measuring) "..." else if (heartRate > 0) "$heartRate" else "--",
            unit = "bpm",
            label = "Nhịp tim",
            normalRange = "60-100",
            measuredValue = if (heartRate > 0) "$heartRate" else "",
            backgroundColor = Color(0xFFDCEEFB),
            valueColor = Color(0xFF6366F1)
        )
    }
}

@Composable
fun SpO2Screen(currentUser: User?, onNavigate: (Screen) -> Unit) {
    var oxygenLevel by remember { mutableStateOf(0) }
    var measuring by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }

    val scope = rememberCoroutineScope()

    fun startMeasurement() {
        measuring = true
        scope.launch {
            delay(3000)
            oxygenLevel = (95..100).random()
            measuring = false
        }
    }

    fun saveRecord() {
        scope.launch {
            val record = MeasurementRecord(
                userId = currentUser?.uid ?: "",
                type = "SPO2",
                date = Date(),
                value = "$oxygenLevel%",
                notes = notes
            )
            FirebaseHelper.saveMeasurement(record)
        }
    }

    MeasurementScreen(
        title = "Độ bão hòa Oxi (SpO2)",
        gradientColors = listOf(Color(0xFF06B6D4), Color(0xFF3B82F6)),
        onNavigate = onNavigate,
        notes = notes,
        onNotesChange = { notes = it },
        onStartMeasurement = { startMeasurement() },
        onSave = { saveRecord() },
        canSave = oxygenLevel > 0,
        measuring = measuring
    ) {
        ResultDisplay(
            value = if (measuring) "..." else if (oxygenLevel > 0) "$oxygenLevel" else "--",
            unit = "%",
            label = "Độ bão hòa Oxy",
            normalRange = "95% - 100%",
            measuredValue = if (oxygenLevel > 0) "$oxygenLevel%" else "",
            backgroundColor = Color(0xFFCFFAFE),
            valueColor = Color(0xFF06B6D4)
        )
    }
}

@Composable
fun TemperatureScreen(currentUser: User?, onNavigate: (Screen) -> Unit) {
    var temperature by remember { mutableStateOf(0f) }
    var measuring by remember { mutableStateOf(false) }
    var notes by remember { mutableStateOf("") }

    val scope = rememberCoroutineScope()

    fun startMeasurement() {
        measuring = true
        scope.launch {
            delay(3000)
            temperature = (365..380).random() / 10f
            measuring = false
        }
    }

    fun saveRecord() {
        scope.launch {
            val record = MeasurementRecord(
                userId = currentUser?.uid ?: "",
                type = "Nhiệt độ",
                date = Date(),
                value = "%.1f°C".format(temperature),
                notes = notes
            )
            FirebaseHelper.saveMeasurement(record)
        }
    }

    MeasurementScreen(
        title = "Nhiệt độ cơ thể",
        gradientColors = listOf(Color(0xFFF59E0B), Color(0xFFF97316)),
        onNavigate = onNavigate,
        notes = notes,
        onNotesChange = { notes = it },
        onStartMeasurement = { startMeasurement() },
        onSave = { saveRecord() },
        canSave = temperature > 0,
        measuring = measuring
    ) {
        ResultDisplay(
            value = if (measuring) "..." else if (temperature > 0) "%.1f".format(temperature) else "--",
            unit = "°C",
            label = "Nhiệt độ cơ thể",
            normalRange = "36.5°C - 37.5°C",
            measuredValue = if (temperature > 0) "%.1f°C".format(temperature) else "",
            backgroundColor = Color(0xFFFED7AA),
            valueColor = Color(0xFFF59E0B)
        )
    }
}

@Composable
fun MeasurementScreen(
    title: String,
    gradientColors: List<Color>,
    onNavigate: (Screen) -> Unit,
    notes: String,
    onNotesChange: (String) -> Unit,
    onStartMeasurement: () -> Unit,
    onSave: () -> Unit,
    canSave: Boolean,
    measuring: Boolean = false,
    content: @Composable () -> Unit
) {
    var showSaveDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xFFF9FAFB))
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.horizontalGradient(gradientColors),
                    shape = RoundedCornerShape(bottomStart = 24.dp, bottomEnd = 24.dp)
                )
                .padding(24.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { onNavigate(Screen.HOME) }) {
                    Icon(Icons.Default.ArrowBack, contentDescription = null, tint = Color.White)
                }
                Spacer(modifier = Modifier.width(8.dp))
                Text(title, fontSize = 20.sp, fontWeight = FontWeight.Bold, color = Color.White)
            }
        }

        Column(
            modifier = Modifier
                .verticalScroll(rememberScrollState())
                .padding(24.dp)
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    content()

                    Spacer(modifier = Modifier.height(24.dp))

                    Button(
                        onClick = onStartMeasurement,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(56.dp),
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = gradientColors[0]
                        ),
                        enabled = !measuring
                    ) {
                        Text(
                            if (measuring) "Đang đo..." else "Bắt đầu đo",
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold
                        )
                    }

                    if (canSave) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = { showSaveDialog = true },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(56.dp),
                            shape = RoundedCornerShape(12.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Color(0xFF10B981)
                            )
                        ) {
                            Icon(Icons.Default.Save, contentDescription = null)
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                "Lưu kết quả",
                                fontSize = 16.sp,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(modifier = Modifier.padding(24.dp)) {
                    Text("Ghi chú", fontSize = 16.sp, fontWeight = FontWeight.Bold)
                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = notes,
                        onValueChange = onNotesChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(120.dp),
                        placeholder = { Text("Thêm ghi chú về phép đo...") }
                    )
                }
            }
        }
    }

    if (showSaveDialog) {
        AlertDialog(
            onDismissRequest = { showSaveDialog = false },
            icon = { Icon(Icons.Default.Save, contentDescription = null) },
            title = { Text("Lưu kết quả") },
            text = { Text("Bạn có muốn lưu kết quả đo này vào lịch sử?") },
            confirmButton = {
                Button(
                    onClick = {
                        onSave()
                        showSaveDialog = false
                        onNavigate(Screen.HOME)
                    }
                ) {
                    Text("Lưu")
                }
            },
            dismissButton = {
                TextButton(onClick = { showSaveDialog = false }) {
                    Text("Hủy")
                }
            }
        )
    }
}

@Composable
fun ResultDisplay(
    value: String,
    unit: String,
    label: String,
    normalRange: String,
    measuredValue: String,
    backgroundColor: Color,
    valueColor: Color
) {
    Column {
        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = backgroundColor),
            shape = RoundedCornerShape(12.dp)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(label, fontSize = 14.sp, color = Color(0xFF6B7280))
                Spacer(modifier = Modifier.height(8.dp))
                Text(value, fontSize = 48.sp, fontWeight = FontWeight.Bold, color = valueColor)
                Text(unit, fontSize = 14.sp, color = Color(0xFF6B7280))
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFF9FAFB)),
            shape = RoundedCornerShape(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Chỉ số bình thường", fontSize = 14.sp, color = Color(0xFF6B7280))
                Text(normalRange, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }

        Spacer(modifier = Modifier.height(8.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(containerColor = Color(0xFFF9FAFB)),
            shape = RoundedCornerShape(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Chỉ số đo được", fontSize = 14.sp, color = Color(0xFF6B7280))
                Text(measuredValue, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            }
        }

        Spacer(modifier = Modifier.height(16.dp))

        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(150.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(Color(0xFFF9FAFB)),
            contentAlignment = Alignment.Center
        ) {
            Text("Đồ thị sẽ hiển thị ở đây",
                fontSize = 14.sp,
                color = Color(0xFF9CA3AF))
        }
    }
}