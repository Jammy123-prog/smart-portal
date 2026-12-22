<template>
  <router-view v-slot="{ Component }">
    <transition name="sp-fade" mode="out-in">
      <component :is="Component" />
    </transition>
  </router-view>
</template>
