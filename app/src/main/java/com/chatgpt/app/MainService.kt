package com.chatgpt.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Build
import android.os.IBinder
import android.util.Log
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.SeekBar
import android.widget.Spinner
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat

class MainService : Service() {

    private var windowManager: WindowManager? = null
    private var floatingView: View? = null
    private val TAG = "ChatGPTEndpoint"

    // Estado
    private var aimbotActive = false
    private var showFov = false
    private var wallHack = false
    private var showLine = false
    private var fovSize = 120f
    private var targetBone = 0 // 0: Cabeça, 1: Pescoço, 2: Peito
    private var triggerMode = 0 // 0: Atirar, 1: Olhar

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        startForeground(1, createNotification())
        initFloatingWindow()
        
        // Loop principal para ler os offsets (Thread separada para não travar)
        Thread {
            while (true) {
                updateCheats()
                Thread.sleep(16) // ~60 FPS
            }
        }.start()
    }

    private fun updateCheats() {
        if (!aimbotActive) return

        // Usando os offsets do arquivo enviado
        val localPlayerAddr = MemoryManager.Offsets.InitBase + MemoryManager.Offsets.LocalPlayer
        val boneBase = localPlayerAddr + MemoryManager.Offsets.BoneAdapter_DummyNode
        
        // Lê a rotação atual para fazer o "puxar"
        val currentRot = MemoryManager.readFloat(localPlayerAddr + MemoryManager.Offsets.AimRotation)
        
        // Se estiver atirando (offset isfiring)
        val isFiring = MemoryManager.readFloat(localPlayerAddr + MemoryManager.Offsets.isfiring) > 0
        
        if (isFiring && (triggerMode == 0 || triggerMode == 1)) {
            // Aplica o offset do bone selecionado
            val boneOffset = when(targetBone) {
                0 -> MemoryManager.Offsets.Head
                1 -> MemoryManager.Offsets.Neck
                else -> MemoryManager.Offsets.Chest
            }
            
            val targetBoneAddr = boneBase + boneOffset
            
            // Escreve a nova rotação (Simulado aqui)
            Log.d(TAG, "Aiming at Bone ${targetBoneAddr}")
        }
    }

    private fun initFloatingWindow() {
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        val layoutInflater = getSystemService(LAYOUT_INFLATER_SERVICE) as LayoutInflater
        floatingView = layoutInflater.inflate(R.layout.activity_main, null)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION.Oreo) 
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY 
            else 
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or 
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED,
            android.graphics.PixelFormat.TRANSLUCENT
        )

        params.gravity = Gravity.TOP or Gravity.START
        params.x = 0
        params.y = 100

        windowManager?.addView(floatingView, params)
        setupUI(floatingView!!)
    }

    private fun setupUI(view: View) {
        val rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(16, 16, 16, 16)
            setBackgroundColor(Color.parseColor("#E6000000"))
            elevation = 10f
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            )
        }

        // Header
        val headerLayout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, 8, 0, 8)
        }

        val titleTv = TextView(this).apply {
            text = "ChatGPT FF [BR]"
            setTextColor(Color.WHITE)
            textSize = 18f
            setPadding(8, 0, 0, 0)
        }

        val closeBtn = ImageButton(this).apply {
            setImageResource(android.R.drawable.ic_menu_close_clear_cancel)
            background = null
            setOnClickListener { stopSelf() }
        }

        headerLayout.addView(titleTv)
        headerLayout.addView(closeBtn)
        rootLayout.addView(headerLayout)

        // Conteúdo
        val scrollView = ScrollView(this)
        val contentLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 16, 0, 0)
        }

        // Botões Gerais
        val section1 = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(0, 8, 0, 8) }
        section1.addView(createRedButton("ATIVAR AIMBOT").apply { setOnClickListener { toggleAimbot() } })
        section1.addView(createRedButton("EXIBIR FOV").apply { setOnClickListener { toggleShowFov() } })
        section1.addView(createRedButton("PUXAR EM PAREDES").apply { setOnClickListener { toggleWallHack() } })
        section1.addView(createRedButton("EXIBIR LINHA").apply { setOnClickListener { toggleShowLine() } })
        contentLayout.addView(section1)

        // SeekBar FOV
        val tvFovLabel = TextView(this).apply {
            text = "Regulagem FOV: ${fovSize.toInt()}"
            setTextColor(Color.parseColor("#FFD50000"))
            textSize = 14f
        }
        val seekBar = SeekBar(this).apply {
            max = 360
            progress = fovSize.toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(p0: SeekBar?, p1: Int, p2: Boolean) {
                    fovSize = p1.toFloat()
                    tvFovLabel.text = "Regulagem FOV: $p1"
                }
                override fun onStartTrackingTouch(p0: SeekBar?) {}
                override fun onStopTrackingTouch(p0: SeekBar?) {}
            })
        }
        contentLayout.apply { addView(tvFovLabel); addView(seekBar) }

        // Spinner Alvo
        val boneSpinner = Spinner(this).apply {
            adapter = android.widget.ArrayAdapter(this@MainService, android.R.layout.simple_spinner_dropdown_item, arrayOf("Cabeça", "Pescoço", "Peito"))
            setOnItemSelectedListener(object : android.widget.AdapterView.OnItemSelectedListener {
                override fun onItemSelected(parent: android.widget.AdapterView<*>?, view: android.view.View?, position: Int, id: Long) {
                    targetBone = position
                    Log.d(TAG, "Bone selected: $position")
                }
                override fun onNothingSelected(parent: android.widget.AdapterView<*>?) {}
            })
        }
        contentLayout.addView(TextView(this).apply { text = "Alvo:"; setTextColor(Color.WHITE); setPadding(0, 8, 0, 0) })
        contentLayout.addView(boneSpinner)

        // Radio Buttons
        val radioGroup = RadioGroup(this).apply { setOrientation(LinearLayout.VERTICAL); setPadding(0, 8, 0, 0) }
        val rbShoot = RadioButton(this).apply { text = "Ao atirar"; isChecked = true; tag = 0; setOnClickListener { triggerMode = 0 } }
        val rbLook = RadioButton(this).apply { text = "Ao olhar"; tag = 1; setOnClickListener { triggerMode = 1 } }
        radioGroup.apply { addView(rbShoot); addView(rbLook) }
        contentLayout.addView(radioGroup)

        scrollView.addView(contentLayout)
        rootLayout.addView(scrollView)
        floatingView?.let { it.removeAllViews(); it.addView(rootLayout) }

        // Touch Logic
        var initialX = 0
        var initialY = 0
        var initialTouchX = 0.0f
        var initialTouchY = 0.0f

        rootLayout.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialX = params.x
                    initialY = params.y
                    initialTouchX = event.rawX
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.x = initialX + (event.rawX - initialTouchX).toInt()
                    params.y = initialY + (event.rawY - initialTouchY).toInt()
                    windowManager?.updateViewLayout(rootLayout, params)
                    true
                }
                else -> false
            }
        }
    }

    private fun createRedButton(text: String): Button {
        return Button(this).apply {
            this.text = text
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#FFD50000"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(0, 8, 0, 8) }
            elevation = 4f
        }
    }

    private fun toggleAimbot() {
        aimbotActive = !aimbotActive
        Toast.makeText(this, "Aimbot: ${if(aimbotActive) "ON" else "OFF"}", Toast.LENGTH_SHORT).show()
    }
    private fun toggleShowFov() { showFov = !showFov; Toast.makeText(this, "FOV: ${if(showFov) "SHOW" else "HIDE"}", Toast.LENGTH_SHORT).show() }
    private fun toggleWallHack() { wallHack = !wallHack; Toast.makeText(this, "Wallhack: ${if(wallHack) "ON" else "OFF"}", Toast.LENGTH_SHORT).show() }
    private fun toggleShowLine() { showLine = !showLine; Toast.makeText(this, "Line: ${if(showLine) "ON" else "OFF"}", Toast.LENGTH_SHORT).show() }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel("floating_channel", "Painel Flutuante", NotificationManager.IMPORTANCE_LOW)
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun createNotification(): Notification {
        return NotificationCompat.Builder(this, "floating_channel")
            .setContentTitle("ChatGPT FF BR")
            .setContentText("Painel ativo e conectado aos offsets")
            .setSmallIcon(R.drawable.icon)
            .build()
    }

    override fun onBind(intent: Intent?): IBinder? { return null }
    override fun onDestroy() {
        super.onDestroy()
        windowManager?.removeView(floatingView)
    }
}
