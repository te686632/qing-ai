import { http } from '@kit.NetworkKit';
import { preferences } from '@kit.ArkData';
import { common, abilityAccessCtrl, Permissions } from '@kit.AbilityKit';
import { photoAccessHelper } from '@kit.MediaLibraryKit';
import { fileIo as fs } from '@kit.CoreFileKit';
import { util } from '@kit.ArkTS';
import { media } from '@kit.MediaKit';

// Qing AI 鸿蒙版 v9，与安卓 v9 对齐：
// - 聊天（智谱 GLM，后端转发）+ 本地历史（Preferences）+ 失败重试
// - 图片识别：PhotoViewPicker 选图 -> base64 -> POST /vision
// - 语音输入：AVRecorder 录 m4a -> base64 -> POST /asr（后端 SenseVoice 识别）
//   不用系统语音识别（国内调不出来，安卓版已验证），录音上传自家服务器最稳
// - 设置：字体小/中/大、老年人模式开关、清空对话
// - 老年人模式：大字、大号红色「说话」按钮、隐藏图片按钮、高对比、
//   /chat 传 elderly=true 回复大白话最多三句、语音录完自动发送
// 注意：无 DevEco 环境，未真机编译实测，API 按 HarmonyOS NEXT 官方文档写法。

const BACKEND_URL: string = 'https://your-backend.example.com';
const PREF_NAME: string = 'qing_ai_store';
const KEY_MESSAGES: string = 'messages_json';
const KEY_FONT_LEVEL: string = 'font_level';
const KEY_ELDERLY: string = 'elderly_mode';
const WELCOME: string = '你好，我是 Qing 的 AI 助手，问我点什么吧。点「图」发图片，点「音」说话。';
const WELCOME_ELDERLY: string = '你好，点红色「说话」按钮，对着手机说话就行。';

interface ChatMessage {
  role: string; // 'user' | 'assistant'
  content: string;
}

interface ChatRequest {
  message: string;
  model: string;
  history: ChatMessage[];
  elderly: boolean;
}

interface VisionRequest {
  image_base64: string;
  prompt: string;
}

interface AsrRequest {
  audio_base64: string;
  format: string;
}

interface ChatResponse {
  reply?: string;
  text?: string;
  error?: string;
  model?: string;
}

@Entry
@Component
struct Index {
  @State messages: ChatMessage[] = [{ role: 'assistant', content: WELCOME }];
  @State inputText: string = '';
  @State loading: boolean = false;
  @State failedText: string = '';
  @State fontLevel: number = 1; // 0小 1中 2大
  @State elderlyMode: boolean = false;
  @State showSettings: boolean = false;
  @State recording: boolean = false;
  @State recognizing: boolean = false;
  @State recordSec: number = 0;
  private listScroller: Scroller = new Scroller();
  private pref: preferences.Preferences | null = null;
  private recorder: media.AVRecorder | null = null;
  private recordFilePath: string = '';
  private recordTimer: number = -1;

  aboutToAppear(): void {
    this.loadLocal();
  }

  aboutToDisappear(): void {
    // 离开页面自动停录，避免占麦克风
    if (this.recording) {
      this.stopRecording(false);
    }
  }

  // ---------- 字号（与安卓 v9 一致）----------
  bubbleFontSize(): number {
    if (this.elderlyMode) {
      return 23;
    }
    return this.fontLevel === 0 ? 14 : (this.fontLevel === 2 ? 19 : 16);
  }

  inputFontSize(): number {
    if (this.elderlyMode) {
      return 20;
    }
    return this.fontLevel === 0 ? 14 : (this.fontLevel === 2 ? 18 : 16);
  }

  // ---------- 本地存储：历史 / 字体 / 老年人模式 ----------
  async getPref(): Promise<preferences.Preferences> {
    if (this.pref === null) {
      const context = getContext(this) as common.UIAbilityContext;
      this.pref = await preferences.getPreferences(context, PREF_NAME);
    }
    return this.pref;
  }

  async loadLocal(): Promise<void> {
    try {
      const pref = await this.getPref();
      this.fontLevel = await pref.get(KEY_FONT_LEVEL, 1) as number;
      this.elderlyMode = await pref.get(KEY_ELDERLY, false) as boolean;
      const savedJson = await pref.get(KEY_MESSAGES, '') as string;
      if (savedJson.length > 0) {
        const saved = JSON.parse(savedJson) as ChatMessage[];
        if (saved.length > 0) {
          this.messages = saved;
          this.scrollToBottom();
          return;
        }
      }
      if (this.elderlyMode) {
        this.messages = [{ role: 'assistant', content: WELCOME_ELDERLY }];
      }
    } catch (err) {
      console.error('loadLocal failed: ' + JSON.stringify(err));
    }
  }

  async saveLocal(): Promise<void> {
    try {
      const pref = await this.getPref();
      await pref.put(KEY_MESSAGES, JSON.stringify(this.messages));
      await pref.put(KEY_FONT_LEVEL, this.fontLevel);
      await pref.put(KEY_ELDERLY, this.elderlyMode);
      await pref.flush();
    } catch (err) {
      console.error('saveLocal failed: ' + JSON.stringify(err));
    }
  }

  clearChat(): void {
    if (this.loading) {
      return;
    }
    this.messages = [{ role: 'assistant', content: this.elderlyMode ? WELCOME_ELDERLY : WELCOME }];
    this.failedText = '';
    this.saveLocal();
  }

  setFontLevel(level: number): void {
    this.fontLevel = level;
    this.saveLocal();
  }

  toggleElderly(): void {
    this.elderlyMode = !this.elderlyMode;
    this.saveLocal();
    this.messages = [...this.messages, {
      role: 'assistant',
      content: this.elderlyMode ? '老年人模式开了，点红色说话。' : '老年人模式关了。'
    }];
    this.saveLocal();
    this.scrollToBottom();
  }

  // ---------- 发送 / 重试 ----------
  sendMessage(): void {
    const text: string = this.inputText.trim();
    if (text.length === 0 || this.loading) {
      return;
    }
    this.inputText = '';
    this.doSend(text, true);
  }

  retrySend(): void {
    if (this.failedText.length === 0 || this.loading) {
      return;
    }
    const text: string = this.failedText;
    this.failedText = '';
    this.doSend(text, false);
  }

  async doSend(text: string, appendUser: boolean): Promise<void> {
    this.loading = true;
    let history: ChatMessage[] = this.messages.slice();
    if (appendUser) {
      this.messages = [...this.messages, { role: 'user', content: text }];
    } else if (history.length > 0 && history[history.length - 1].role === 'user') {
      history = history.slice(0, history.length - 1);
    }
    this.saveLocal();
    this.scrollToBottom();

    const requestBody: ChatRequest = {
      message: text,
      model: 'glm',
      history: history,
      elderly: this.elderlyMode
    };
    const httpRequest = http.createHttp();
    try {
      const response = await httpRequest.request(BACKEND_URL + '/chat', {
        method: http.RequestMethod.POST,
        header: { 'Content-Type': 'application/json' },
        extraData: JSON.stringify(requestBody),
        connectTimeout: 10000,
        readTimeout: 60000
      });
      const data: ChatResponse = JSON.parse(response.result as string) as ChatResponse;
      if (response.responseCode === 200 && data.reply) {
        this.messages = [...this.messages, { role: 'assistant', content: data.reply }];
        this.failedText = '';
      } else {
        const errText: string = data.error ? data.error : '请求失败，状态码 ' + response.responseCode;
        this.messages = [...this.messages, {
          role: 'assistant',
          content: '出错了：' + errText + '（点下方「重试」再发一次）'
        }];
        this.failedText = text;
      }
    } catch (err) {
      this.messages = [...this.messages, {
        role: 'assistant',
        content: this.elderlyMode
          ? '连不上网，检查一下网络，点「重试」再试。'
          : '连不上后端，请确认后端已启动、地址正确。错误：' + JSON.stringify(err) +
            '（点下方「重试」再发一次）'
      }];
      this.failedText = text;
    } finally {
      httpRequest.destroy();
      this.loading = false;
      this.saveLocal();
      this.scrollToBottom();
    }
  }

  // ---------- 图片识别 ----------
  async pickAndSendImage(): Promise<void> {
    if (this.loading) {
      return;
    }
    try {
      const picker = new photoAccessHelper.PhotoViewPicker();
      const result = await picker.select({
        MIMEType: photoAccessHelper.PhotoViewMIMETypes.IMAGE_TYPE,
        maxSelectNumber: 1
      });
      if (result.photoUris.length === 0) {
        return;
      }
      let prompt: string = this.inputText.trim().length > 0
        ? this.inputText.trim()
        : '描述这张图片的内容，提取图中的文字（如有），用中文回答。';
      if (this.elderlyMode) {
        prompt = prompt + '。请用大白话，最多三句短话回答。';
      }
      this.inputText = '';
      const file = await fs.open(result.photoUris[0], fs.OpenMode.READ_ONLY);
      const stat = await fs.stat(file.fd);
      // 后端图片 base64 上限 6MB，鸿蒙版暂不压缩，超大图先拦住提示
      if (stat.size > 4 * 1024 * 1024) {
        await fs.close(file);
        this.messages = [...this.messages, {
          role: 'assistant',
          content: '这张图太大了，换一张小一点的图再试。'
        }];
        this.saveLocal();
        return;
      }
      const buffer = new ArrayBuffer(stat.size);
      await fs.read(file.fd, buffer);
      await fs.close(file);
      const b64: string = new util.Base64Helper().encodeToStringSync(new Uint8Array(buffer));
      await this.doSendVision(b64, prompt);
    } catch (err) {
      this.messages = [...this.messages, {
        role: 'assistant',
        content: '图片读取失败：' + JSON.stringify(err)
      }];
      this.saveLocal();
    }
  }

  async doSendVision(b64: string, prompt: string): Promise<void> {
    this.loading = true;
    this.messages = [...this.messages, { role: 'user', content: '[图片] ' + prompt }];
    this.saveLocal();
    this.scrollToBottom();
    const body: VisionRequest = { image_base64: b64, prompt: prompt };
    const httpRequest = http.createHttp();
    try {
      const response = await httpRequest.request(BACKEND_URL + '/vision', {
        method: http.RequestMethod.POST,
        header: { 'Content-Type': 'application/json' },
        extraData: JSON.stringify(body),
        connectTimeout: 10000,
        readTimeout: 90000
      });
      const data: ChatResponse = JSON.parse(response.result as string) as ChatResponse;
      const text: string = (response.responseCode === 200 && data.reply)
        ? data.reply
        : '图片识别失败：' + (data.error ? data.error : '状态码 ' + response.responseCode);
      this.messages = [...this.messages, { role: 'assistant', content: text }];
    } catch (err) {
      this.messages = [...this.messages, {
        role: 'assistant',
        content: '图片识别连不上后端：' + JSON.stringify(err)
      }];
    } finally {
      httpRequest.destroy();
      this.loading = false;
      this.saveLocal();
      this.scrollToBottom();
    }
  }

  // ---------- 语音：录音上传 /asr ----------
  async requestMicPermission(): Promise<boolean> {
    try {
      const context = getContext(this) as common.UIAbilityContext;
      const atManager = abilityAccessCtrl.createAtManager();
      const permissions: Permissions[] = ['ohos.permission.MICROPHONE'];
      const result = await atManager.requestPermissionsFromUser(context, permissions);
      // authResults: 0=允许，-1=拒绝
      return result.authResults.length > 0 && result.authResults[0] === 0;
    } catch (err) {
      console.error('requestMicPermission failed: ' + JSON.stringify(err));
      return false;
    }
  }

  async toggleRecording(): Promise<void> {
    if (this.recognizing || this.loading) {
      return;
    }
    if (this.recording) {
      await this.stopRecording(true);
    } else {
      await this.startRecording();
    }
  }

  async startRecording(): Promise<void> {
    const granted: boolean = await this.requestMicPermission();
    if (!granted) {
      this.messages = [...this.messages, {
        role: 'assistant',
        content: '没有麦克风权限，去系统设置里给 Qing AI 助手开麦克风，再试。'
      }];
      this.saveLocal();
      this.scrollToBottom();
      return;
    }
    try {
      const context = getContext(this) as common.UIAbilityContext;
      this.recordFilePath = context.cacheDir + '/qing_voice.m4a';
      const file = fs.openSync(this.recordFilePath,
        fs.OpenMode.CREATE | fs.OpenMode.READ_WRITE | fs.OpenMode.TRUNC);
      const recorder: media.AVRecorder = await media.createAVRecorder();
      const config: media.AVRecorderConfig = {
        audioSourceType: media.AVSourceType.AV_SOURCE_TYPE_MIC,
        profile: {
          fileFormat: media.ContainerFormatType.CFT_MPEG_4A,
          audioEncoder: media.CodecMimeType.AUDIO_AAC,
          audioSampleRate: 16000,
          audioChannels: 1,
          audioBitRate: 64000
        },
        url: 'fd://' + file.fd
      };
      await recorder.prepare(config);
      await recorder.start();
      fs.closeSync(file);
      this.recorder = recorder;
      this.recording = true;
      this.recordSec = 0;
      this.recordTimer = setInterval(() => {
        this.recordSec += 1;
        if (this.recordSec >= 60) {
          this.stopRecording(true); // 最长60秒自动停
        }
      }, 1000);
    } catch (err) {
      this.messages = [...this.messages, {
        role: 'assistant',
        content: '录音启动失败：' + JSON.stringify(err)
      }];
      this.saveLocal();
      this.scrollToBottom();
    }
  }

  async stopRecording(upload: boolean): Promise<void> {
    if (this.recordTimer !== -1) {
      clearInterval(this.recordTimer);
      this.recordTimer = -1;
    }
    this.recording = false;
    try {
      if (this.recorder !== null) {
        await this.recorder.stop();
        await this.recorder.reset();
        await this.recorder.release();
        this.recorder = null;
      }
    } catch (err) {
      console.error('stopRecording failed: ' + JSON.stringify(err));
      this.recorder = null;
    }
    if (upload) {
      await this.uploadAsr();
    }
  }

  async uploadAsr(): Promise<void> {
    this.recognizing = true;
    const httpRequest = http.createHttp();
    try {
      const file = fs.openSync(this.recordFilePath, fs.OpenMode.READ_ONLY);
      const stat = fs.statSync(file.fd);
      if (stat.size < 2000) {
        fs.closeSync(file);
        this.messages = [...this.messages, {
          role: 'assistant',
          content: '声音太小，靠近手机再说一次。'
        }];
        this.saveLocal();
        this.scrollToBottom();
        return;
      }
      const buffer = new ArrayBuffer(stat.size);
      fs.readSync(file.fd, buffer);
      fs.closeSync(file);
      const b64: string = new util.Base64Helper().encodeToStringSync(new Uint8Array(buffer));
      const body: AsrRequest = { audio_base64: b64, format: 'm4a' };
      const response = await httpRequest.request(BACKEND_URL + '/asr', {
        method: http.RequestMethod.POST,
        header: { 'Content-Type': 'application/json' },
        extraData: JSON.stringify(body),
        connectTimeout: 10000,
        readTimeout: 120000
      });
      const data: ChatResponse = JSON.parse(response.result as string) as ChatResponse;
      const text: string = data.text ? data.text.trim() : '';
      if (response.responseCode === 200 && text.length > 0) {
        if (this.elderlyMode) {
          // 老年人模式录完直接发送，少一步
          this.doSend(text, true);
        } else {
          this.inputText = text;
        }
      } else {
        this.messages = [...this.messages, {
          role: 'assistant',
          content: '没听清，再说一次。' + (data.error ? '（' + data.error + '）' : '')
        }];
        this.saveLocal();
        this.scrollToBottom();
      }
    } catch (err) {
      this.messages = [...this.messages, {
        role: 'assistant',
        content: this.elderlyMode
          ? '识别失败，检查网络再试。'
          : '语音识别连不上后端：' + JSON.stringify(err)
      }];
      this.saveLocal();
      this.scrollToBottom();
    } finally {
      httpRequest.destroy();
      this.recognizing = false;
    }
  }

  micButtonText(): string {
    if (this.recognizing) {
      return this.elderlyMode ? '等一下' : '识别中';
    }
    if (this.recording) {
      return this.elderlyMode ? '说完点我 ' + this.recordSec + '秒' : '停' + this.recordSec + 's';
    }
    return this.elderlyMode ? '说话' : '音';
  }

  scrollToBottom(): void {
    setTimeout(() => {
      if (this.messages.length > 0) {
        this.listScroller.scrollToIndex(this.messages.length - 1, true);
      }
    }, 100);
  }

  build() {
    Column() {
      // 标题栏 + 设置入口
      Row() {
        Button('清空')
          .fontSize(13)
          .height(32)
          .backgroundColor('#2F5CB8')
          .fontColor(Color.White)
          .enabled(!this.loading)
          .onClick(() => {
            this.clearChat();
          })
        Blank()
        Column() {
          Text('Qing AI 助手')
            .fontSize(20)
            .fontWeight(FontWeight.Bold)
            .fontColor(Color.White)
          Text('智谱 GLM')
            .fontSize(12)
            .fontColor('#DCE8FF')
        }
        Blank()
        Button('⚙')
          .fontSize(16)
          .height(32)
          .backgroundColor('#2F5CB8')
          .fontColor(Color.White)
          .opacity(this.elderlyMode ? 0.55 : 1)
          .onClick(() => {
            this.showSettings = !this.showSettings;
          })
      }
      .width('100%')
      .height(64)
      .padding({ left: 12, right: 12 })
      .backgroundColor('#3B6FE0')

      // 设置面板：字体三档 / 老年人模式 / 清空
      if (this.showSettings) {
        Column() {
          Row() {
            Text('字体')
              .fontSize(16)
              .layoutWeight(1)
            Button('小')
              .height(36)
              .margin({ right: 8 })
              .backgroundColor(this.fontLevel === 0 ? '#3B6FE0' : '#EDEFF3')
              .fontColor(this.fontLevel === 0 ? Color.White : '#222222')
              .onClick(() => {
                this.setFontLevel(0);
              })
            Button('中')
              .height(36)
              .margin({ right: 8 })
              .backgroundColor(this.fontLevel === 1 ? '#3B6FE0' : '#EDEFF3')
              .fontColor(this.fontLevel === 1 ? Color.White : '#222222')
              .onClick(() => {
                this.setFontLevel(1);
              })
            Button('大')
              .height(36)
              .backgroundColor(this.fontLevel === 2 ? '#3B6FE0' : '#EDEFF3')
              .fontColor(this.fontLevel === 2 ? Color.White : '#222222')
              .onClick(() => {
                this.setFontLevel(2);
              })
          }
          .width('100%')
          .padding({ top: 6, bottom: 6 })

          Button(this.elderlyMode ? '老年人模式：开（点这里关）' : '老年人模式：关（点这里开）')
            .width('100%')
            .height(48)
            .fontSize(this.elderlyMode ? 19 : 16)
            .backgroundColor(this.elderlyMode ? '#C62828' : '#EDEFF3')
            .fontColor(this.elderlyMode ? Color.White : '#334155')
            .margin({ top: 6, bottom: 6 })
            .onClick(() => {
              this.toggleElderly();
            })

          Button('清空对话')
            .width('100%')
            .height(44)
            .fontSize(16)
            .backgroundColor('#EDEFF3')
            .fontColor('#B3261E')
            .enabled(!this.loading)
            .onClick(() => {
              this.clearChat();
              this.showSettings = false;
            })
        }
        .width('100%')
        .padding({ left: 12, right: 12, top: 8, bottom: 8 })
        .backgroundColor(Color.White)
      }

      // 消息列表
      List({ scroller: this.listScroller }) {
        ForEach(this.messages, (msg: ChatMessage, index: number) => {
          ListItem() {
            Row() {
              if (msg.role === 'user') {
                Blank()
              }
              Text(msg.content)
                .fontSize(this.bubbleFontSize())
                .lineHeight(this.elderlyMode ? 34 : 24)
                .fontColor(msg.role === 'user' ? Color.White : (this.elderlyMode ? Color.Black : '#222222'))
                .padding({ left: 12, right: 12, top: 8, bottom: 8 })
                .backgroundColor(msg.role === 'user'
                  ? (this.elderlyMode ? '#0D47A1' : '#3B6FE0')
                  : (this.elderlyMode ? Color.White : '#EDEFF3'))
                .border({
                  width: this.elderlyMode && msg.role !== 'user' ? 2 : 0,
                  color: '#999999'
                })
                .borderRadius(12)
                .constraintSize({ maxWidth: '78%' })
              if (msg.role !== 'user') {
                Blank()
              }
            }
            .width('100%')
            .padding({ left: 12, right: 12, top: 4, bottom: 4 })
          }
        }, (msg: ChatMessage, index: number) => index + '_' + msg.role + '_' + msg.content.length)

        if (this.loading) {
          ListItem() {
            Row() {
              LoadingProgress()
                .width(20)
                .height(20)
              Text(this.elderlyMode ? '等一下…' : 'AI 思考中…')
                .fontSize(this.elderlyMode ? 20 : 14)
                .fontColor('#888888')
                .margin({ left: 8 })
            }
            .padding({ left: 12, top: 6, bottom: 6 })
          }
        }
      }
      .layoutWeight(1)
      .width('100%')
      .backgroundColor(this.elderlyMode ? '#FFFFFF' : '#F7F8FA')

      // 发送失败重试条
      if (this.failedText.length > 0 && !this.loading) {
        Row() {
          Text('上一条发送失败')
            .fontSize(this.elderlyMode ? 20 : 14)
            .fontColor('#B3261E')
            .layoutWeight(1)
          Button('重试')
            .fontSize(this.elderlyMode ? 20 : 14)
            .height(this.elderlyMode ? 52 : 36)
            .backgroundColor('#B3261E')
            .fontColor(Color.White)
            .onClick(() => {
              this.retrySend();
            })
        }
        .width('100%')
        .padding({ left: 12, right: 12, top: 6, bottom: 6 })
        .backgroundColor('#FDECEA')
      }

      // 输入区：图（老年人模式隐藏）+ 音/说话 + 输入框 + 发送
      Row() {
        if (!this.elderlyMode) {
          Button('图')
            .height(44)
            .margin({ right: 8 })
            .enabled(!this.loading && !this.recording)
            .onClick(() => {
              this.pickAndSendImage();
            })
        }
        Button(this.micButtonText())
          .height(this.elderlyMode ? 64 : 44)
          .fontSize(this.elderlyMode ? 22 : 14)
          .padding({
            left: this.elderlyMode ? 26 : 13,
            right: this.elderlyMode ? 26 : 13,
            top: this.elderlyMode ? 18 : 10,
            bottom: this.elderlyMode ? 18 : 10
          })
          .backgroundColor(this.elderlyMode ? '#C62828' : '#FCE7F3')
          .fontColor(this.elderlyMode ? Color.White : '#DB2777')
          .margin({ right: 8 })
          .enabled(!this.recognizing && !this.loading)
          .onClick(() => {
            this.toggleRecording();
          })
        TextInput({
          placeholder: this.recording
            ? (this.elderlyMode ? '正在听，说完再点红色按钮' : '正在录音，再点「停」识别')
            : (this.elderlyMode ? '点红色「说话」' : '输入消息…'),
          text: this.inputText
        })
          .layoutWeight(1)
          .height(this.elderlyMode ? 64 : 44)
          .fontSize(this.inputFontSize())
          .fontColor(this.elderlyMode ? Color.Black : '#1E293B')
          .onChange((value: string) => {
            this.inputText = value;
          })
          .onSubmit(() => {
            this.sendMessage();
          })
        Button(this.loading ? (this.elderlyMode ? '等一下' : '发送中') : '发送')
          .height(this.elderlyMode ? 64 : 44)
          .fontSize(this.elderlyMode ? 20 : 15)
          .padding({
            left: this.elderlyMode ? 28 : 22,
            right: this.elderlyMode ? 28 : 22,
            top: this.elderlyMode ? 18 : 12,
            bottom: this.elderlyMode ? 18 : 12
          })
          .margin({ left: 8 })
          .enabled(!this.loading && !this.recording)
          .onClick(() => {
            this.sendMessage();
          })
      }
      .width('100%')
      .padding(12)
      .backgroundColor(Color.White)
    }
    .width('100%')
    .height('100%')
  }
}
