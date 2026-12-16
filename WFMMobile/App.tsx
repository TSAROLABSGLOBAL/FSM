// App.tsx — Root entry point
import React from 'react';
import { StatusBar } from 'expo-status-bar';
import { AuthProvider } from './src/presentation/navigation/AuthContext';
import RootNavigator from './src/presentation/navigation/RootNavigator';

export default function App() {
  return (
    <AuthProvider>
      <StatusBar style="auto" />
      <RootNavigator />
    </AuthProvider>
  );
}
