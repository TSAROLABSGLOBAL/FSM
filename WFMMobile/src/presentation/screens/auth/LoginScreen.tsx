import React, { useState } from 'react';
import {
    View, Text, TextInput, TouchableOpacity, StyleSheet,
    KeyboardAvoidingView, Platform, ScrollView, ActivityIndicator, Alert,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useNavigation } from '@react-navigation/native';
import { useAuth } from '../../navigation/AuthContext';

export default function LoginScreen() {
    const { loginWithEmail, loginWithGoogle, isLoading, error, clearError } = useAuth();
    const navigation = useNavigation<any>();
    const [email, setEmail] = useState('');
    const [password, setPassword] = useState('');
    const [showPw, setShowPw] = useState(false);

    const handleLogin = async () => {
        if (!email.trim() || !password) {
            Alert.alert('Missing Fields', 'Please enter your enterprise email and password.');
            return;
        }
        try { await loginWithEmail(email.trim(), password); } catch { /* shown via error state */ }
    };

    return (
        <KeyboardAvoidingView style={styles.flex} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
            <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">

                {/* Brand */}
                <View style={styles.brand}>
                    <View style={styles.logoCircle}>
                        <Ionicons name="construct" size={42} color="#fff" />
                    </View>
                    <Text style={styles.brandTitle}>WFM Unified</Text>
                    <Text style={styles.brandSub}>Field Service Management</Text>
                </View>

                {/* Card */}
                <View style={styles.card}>
                    <Text style={styles.cardTitle}>Sign In</Text>
                    <Text style={styles.cardSub}>Use your enterprise account to continue</Text>

                    {/* Error */}
                    {error ? (
                        <TouchableOpacity style={styles.errorBanner} onPress={clearError}>
                            <Ionicons name="alert-circle" size={16} color="#EF4444" />
                            <Text style={styles.errorText}>{error}</Text>
                            <Ionicons name="close" size={14} color="#EF4444" />
                        </TouchableOpacity>
                    ) : null}

                    {/* Email */}
                    <View style={styles.inputWrap}>
                        <Ionicons name="mail-outline" size={18} color="#9CA3AF" style={styles.inputIcon} />
                        <TextInput
                            style={styles.input}
                            placeholder="Enterprise email"
                            placeholderTextColor="#9CA3AF"
                            keyboardType="email-address"
                            autoCapitalize="none"
                            autoCorrect={false}
                            value={email}
                            onChangeText={setEmail}
                            onFocus={clearError}
                        />
                    </View>

                    {/* Password */}
                    <View style={styles.inputWrap}>
                        <Ionicons name="lock-closed-outline" size={18} color="#9CA3AF" style={styles.inputIcon} />
                        <TextInput
                            style={{ flex: 1, fontSize: 15, color: '#111827' }}
                            placeholder="Password"
                            placeholderTextColor="#9CA3AF"
                            secureTextEntry={!showPw}
                            value={password}
                            onChangeText={setPassword}
                            onFocus={clearError}
                        />
                        <TouchableOpacity onPress={() => setShowPw(!showPw)} hitSlop={{ top: 10, bottom: 10, left: 10, right: 10 }}>
                            <Ionicons name={showPw ? 'eye-off-outline' : 'eye-outline'} size={18} color="#9CA3AF" />
                        </TouchableOpacity>
                    </View>

                    {/* Sign In button */}
                    <TouchableOpacity style={styles.primaryBtn} onPress={handleLogin} disabled={isLoading}>
                        {isLoading
                            ? <ActivityIndicator color="#fff" />
                            : <Text style={styles.primaryBtnText}>Sign In with Email</Text>}
                    </TouchableOpacity>

                    {/* Divider */}
                    <View style={styles.divider}>
                        <View style={styles.divLine} />
                        <Text style={styles.divText}>or</Text>
                        <View style={styles.divLine} />
                    </View>

                    {/* Google */}
                    <TouchableOpacity style={styles.googleBtn} onPress={loginWithGoogle} disabled={isLoading}>
                        <Ionicons name="logo-google" size={20} color="#4285F4" style={{ marginRight: 10 }} />
                        <Text style={styles.googleText}>Continue with Google</Text>
                    </TouchableOpacity>

                    {/* Register link */}
                    <TouchableOpacity style={styles.registerLink} onPress={() => navigation.navigate('Register')}>
                        <Text style={styles.registerText}>
                            Don't have an account?{'  '}
                            <Text style={styles.registerHighlight}>Register</Text>
                        </Text>
                    </TouchableOpacity>

                </View>
            </ScrollView>
        </KeyboardAvoidingView>
    );
}

const styles = StyleSheet.create({
    flex: { flex: 1, backgroundColor: '#F97316' },
    container: { flexGrow: 1, justifyContent: 'center', padding: 24, paddingTop: 60 },
    brand: { alignItems: 'center', marginBottom: 28 },
    logoCircle: { width: 76, height: 76, borderRadius: 38, backgroundColor: 'rgba(255,255,255,0.22)', alignItems: 'center', justifyContent: 'center', marginBottom: 12 },
    brandTitle: { fontSize: 30, fontWeight: '800', color: '#fff', letterSpacing: -0.5 },
    brandSub: { fontSize: 14, color: 'rgba(255,255,255,0.82)', marginTop: 4 },
    card: { backgroundColor: '#fff', borderRadius: 22, padding: 26, shadowColor: '#000', shadowOpacity: 0.14, shadowRadius: 24, elevation: 10 },
    cardTitle: { fontSize: 24, fontWeight: '800', color: '#111827' },
    cardSub: { fontSize: 13, color: '#6B7280', marginTop: 3, marginBottom: 20 },
    errorBanner: { flexDirection: 'row', alignItems: 'center', backgroundColor: '#FEF2F2', borderRadius: 10, padding: 12, marginBottom: 14, gap: 8 },
    errorText: { flex: 1, color: '#EF4444', fontSize: 13 },
    inputWrap: { flexDirection: 'row', alignItems: 'center', borderWidth: 1.5, borderColor: '#E5E7EB', borderRadius: 12, paddingHorizontal: 14, height: 52, marginBottom: 14, backgroundColor: '#F9FAFB' },
    inputIcon: { marginRight: 10 },
    input: { flex: 1, fontSize: 15, color: '#111827' },
    primaryBtn: { backgroundColor: '#F97316', borderRadius: 12, height: 52, alignItems: 'center', justifyContent: 'center', marginTop: 4, shadowColor: '#F97316', shadowOpacity: 0.35, shadowRadius: 8, elevation: 4 },
    primaryBtnText: { color: '#fff', fontSize: 16, fontWeight: '700' },
    divider: { flexDirection: 'row', alignItems: 'center', marginVertical: 18 },
    divLine: { flex: 1, height: 1, backgroundColor: '#E5E7EB' },
    divText: { marginHorizontal: 12, color: '#9CA3AF', fontSize: 13 },
    googleBtn: { flexDirection: 'row', alignItems: 'center', justifyContent: 'center', borderWidth: 1.5, borderColor: '#E5E7EB', borderRadius: 12, height: 52 },
    googleText: { fontSize: 15, fontWeight: '600', color: '#374151' },
    registerLink: { marginTop: 20, alignItems: 'center' },
    registerText: { fontSize: 14, color: '#6B7280' },
    registerHighlight: { color: '#F97316', fontWeight: '700' },
});
