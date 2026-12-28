<template>
  <view class="page">
    <view class="head">
      <text class="title">谷子排版预览</text>
      <text class="sub">上传吧唧 / 立牌，拖到痛包上排好再动手</text>
    </view>
    <view class="board-wrap">
      <view class="board" :style="boardStyle" @tap="selectedId = null">
        <view v-if="template === 'bag'" class="bag-window"></view>
        <view v-if="template === 'shelf'" class="shelf-line shelf-line--1"></view>
        <view v-if="template === 'shelf'" class="shelf-line shelf-line--2"></view>
        <view v-if="template === 'shelf'" class="shelf-line shelf-line--3"></view>
        <view v-if="!items.length" class="empty">
          <text class="empty-icon">✿</text>
          <text>点下面「添加谷子」上传图片</text>
          <text class="empty-tip">单指拖动 · 双指缩放旋转</text>
        </view>
        <view v-for="item in items" :key="item.id" class="item" :class="{ 'item--selected': item.id === selectedId }" :style="itemStyle(item)" @tap.stop="selectedId = item.id" @touchstart.stop="onTouchStart($event, item)" @touchmove.stop.prevent="onTouchMove($event, item)" @touchend.stop="onTouchEnd">
          <image class="item-img" :class="{ 'item-img--circle': item.shape === 'circle' }" :src="item.src" mode="aspectFill" />
        </view>
      </view>
    </view>
    <view class="row">
      <view class="btn btn--main" @tap="addImages"><text>＋ 添加谷子</text></view>
      <view class="btn" @tap="exportImage"><text>{{ exporting ? '导出中…' : '导出效果图' }}</text></view>
      <view class="btn" @tap="clearAll"><text>清空</text></view>
    </view>
    <view class="section">
      <text class="section-title">背景模板</text>
      <view class="chips">
        <view v-for="t in templates" :key="t.value" class="chip" :class="{ 'chip--on': template === t.value }" @tap="template = t.value"><text>{{ t.label }}</text></view>
      </view>
      <view class="chips">
        <view v-for="c in colors" :key="c" class="swatch" :class="{ 'swatch--on': bg === c }" :style="{ background: c }" @tap="bg = c"></view>
      </view>
    </view>
    <view v-if="selected" class="section">
      <text class="section-title">选中谷子</text>
      <view class="chips">
        <view class="chip" @tap="scaleSelected(1.15)"><text>放大</text></view>
        <view class="chip" @tap="scaleSelected(0.87)"><text>缩小</text></view>
        <view class="chip" @tap="rotateSelected(-15)"><text>↺ 旋转</text></view>
        <view class="chip" @tap="rotateSelected(15)"><text>↻ 旋转</text></view>
        <view class="chip" @tap="toggleShape"><text>{{ selected.shape === 'circle' ? '切方形' : '切圆形' }}</text></view>
        <view class="chip" @tap="moveLayer(1)"><text>上移一层</text></view>
        <view class="chip" @tap="moveLayer(-1)"><text>下移一层</text></view>
        <view class="chip chip--danger" @tap="removeSelected"><text>删除</text></view>
      </view>
    </view>
    <text class="foot">共 {{ items.length }} 个谷子 · 图片只在本机排版，不上传</text>
    <canvas canvas-id="exportCanvas" class="export-canvas" :style="{ width: '700px', height: '700px' }"></canvas>
  </view>
</template>

<script>
import { ref, computed } from "vue";
import Taro from "@tarojs/taro";
import "./index.scss";

export default {
  setup() {
    const items = ref([]);
    const selectedId = ref(null);
    const template = ref("bag");
    const bg = ref("#fff0f6");
    const exporting = ref(false);
    const templates = [
      { label: "痛包", value: "bag" },
      { label: "展示架", value: "shelf" },
      { label: "纯色板", value: "plain" },
    ];
    const colors = ["#fff0f6", "#e8f4ff", "#eaf7ea", "#fff6e0", "#f1eaff", "#222222", "#ffffff"];
    let seq = 0;
    let touch = null;
    const selected = computed(() => items.value.find((i) => i.id === selectedId.value) || null);
    const boardStyle = computed(() => ({ background: bg.value }));
    function itemStyle(item) {
      return { left: item.x + "rpx", top: item.y + "rpx", width: item.size + "rpx", height: item.size + "rpx", transform: `rotate(${item.rotate}deg)`, zIndex: item.z };
    }
    async function addImages() {
      try {
        const res = await Taro.chooseImage({ count: 9, sizeType: ["compressed"], sourceType: ["album", "camera"] });
        const paths = res.tempFilePaths || [];
        paths.forEach((src) => {
          seq += 1;
          const n = items.value.length;
          items.value.push({ id: seq, src, shape: "circle", size: 180, rotate: 0, z: n + 1, x: 60 + (n % 3) * 200, y: 80 + Math.floor(n / 3) * 200 });
          selectedId.value = seq;
        });
        if (paths.length) Taro.showToast({ title: `已添加 ${paths.length} 个`, icon: "none" });
      } catch (e) {}
    }
    function dist(a, b) { return Math.hypot(a.clientX - b.clientX, a.clientY - b.clientY); }
    function angle(a, b) { return Math.atan2(b.clientY - a.clientY, b.clientX - a.clientX) * 180 / Math.PI; }
    function ratio() { try { return 750 / (Taro.getSystemInfoSync().windowWidth || 375); } catch (e) { return 2; } }
    function onTouchStart(e, item) {
      selectedId.value = item.id;
      const ts = e.touches || [];
      touch = { id: item.id, x: item.x, y: item.y, size: item.size, rotate: item.rotate, startX: ts[0] ? ts[0].clientX : 0, startY: ts[0] ? ts[0].clientY : 0, startDist: ts.length > 1 ? dist(ts[0], ts[1]) : 0, startAngle: ts.length > 1 ? angle(ts[0], ts[1]) : 0 };
    }
    function onTouchMove(e, item) {
      if (!touch || touch.id !== item.id) return;
      const ts = e.touches || [];
      if (ts.length > 1 && touch.startDist > 0) {
        item.size = Math.min(560, Math.max(60, touch.size * dist(ts[0], ts[1]) / touch.startDist));
        item.rotate = touch.rotate + (angle(ts[0], ts[1]) - touch.startAngle);
      } else if (ts.length === 1) {
        const r = ratio();
        item.x = touch.x + (ts[0].clientX - touch.startX) * r;
        item.y = touch.y + (ts[0].clientY - touch.startY) * r;
      }
    }
    function onTouchEnd() { touch = null; }
    function scaleSelected(f) { if (selected.value) selected.value.size = Math.min(560, Math.max(60, selected.value.size * f)); }
    function rotateSelected(d) { if (selected.value) selected.value.rotate += d; }
    function toggleShape() { if (selected.value) selected.value.shape = selected.value.shape === "circle" ? "rect" : "circle"; }
    function moveLayer(dir) {
      if (!selected.value) return;
      const sorted = [...items.value].sort((a, b) => a.z - b.z);
      const idx = sorted.findIndex((i) => i.id === selectedId.value);
      const swap = sorted[idx + dir];
      if (!swap) return;
      const z = selected.value.z; selected.value.z = swap.z; swap.z = z;
    }
    function removeSelected() { items.value = items.value.filter((i) => i.id !== selectedId.value); selectedId.value = null; }
    function clearAll() { items.value = []; selectedId.value = null; }
    async function exportImage() {
      if (!items.value.length) { Taro.showToast({ title: "先添加谷子", icon: "none" }); return; }
      if (exporting.value) return;
      exporting.value = true;
      try {
        const S = 700;
        const ctx = Taro.createCanvasContext("exportCanvas");
        ctx.setFillStyle(bg.value); ctx.fillRect(0, 0, S, S);
        if (template.value === "bag") { ctx.setStrokeStyle("rgba(0,0,0,0.18)"); ctx.setLineWidth(6); ctx.strokeRect(36, 36, S - 72, S - 72); }
        else if (template.value === "shelf") { ctx.setFillStyle("rgba(0,0,0,0.15)"); [0.34, 0.62, 0.9].forEach((f) => ctx.fillRect(30, S * f, S - 60, 8)); }
        const sorted = [...items.value].sort((a, b) => a.z - b.z);
        for (const item of sorted) {
          ctx.save();
          ctx.translate(item.x + item.size / 2, item.y + item.size / 2);
          ctx.rotate(item.rotate * Math.PI / 180);
          ctx.beginPath();
          if (item.shape === "circle") ctx.arc(0, 0, item.size / 2, 0, 2 * Math.PI);
          else ctx.rect(-item.size / 2, -item.size / 2, item.size, item.size);
          ctx.clip();
          ctx.drawImage(item.src, -item.size / 2, -item.size / 2, item.size, item.size);
          ctx.restore();
        }
        await new Promise((resolve) => ctx.draw(false, resolve));
        const res = await Taro.canvasToTempFilePath({ canvasId: "exportCanvas", width: S, height: S, destWidth: S, destHeight: S });
        try { await Taro.saveImageToPhotosAlbum({ filePath: res.tempFilePath }); Taro.showToast({ title: "已保存到相册", icon: "success" }); }
        catch (e) { await Taro.previewImage({ urls: [res.tempFilePath] }); }
      } catch (e) { Taro.showToast({ title: "导出失败，再试一次", icon: "none" }); }
      finally { exporting.value = false; }
    }
    return { items, selectedId, selected, template, templates, bg, colors, exporting, boardStyle, itemStyle, addImages, onTouchStart, onTouchMove, onTouchEnd, scaleSelected, rotateSelected, toggleShape, moveLayer, removeSelected, clearAll, exportImage };
  },
};
</script>
