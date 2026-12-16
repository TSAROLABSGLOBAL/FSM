// Presentation Layer: Register Screen
import React, { useState } from 'react';
import {
    View, Text, TextInput, TouchableOpacity, StyleSheet,
    KeyboardAvoidingView, Platform, ScrollView, ActivityIndicator, Alert,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useAuth } from '../../navigation/AuthContext';
import { useNavigation } from '@react-navigation/native';

export default function RegisterScreen() {
    const { register, isLoading, error } = useAuth();
    const navigation = useNavigation<any>();
    const [name, setName] = useState('');
    const [email, setEmail] = useState('');
    const [password, setPassword] = useState('');

    const handleRegister = async () => {
        if (!name || !email || !password) {
            Alert.alert('Missing Fields', 'Please fill in all fields.');
            return;
        }
        if (!email.trim().includes('@')) {
            Alert.alert('Invalid Email', 'Please use your enterprise email address.');
            return;
        }
        try {
            await register(name.trim(), email.trim(), password);
        } catch {
            // error handled via context
        }
    };

    return (
        <KeyboardAvoidingView style={styles.flex} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
            <ScrollView contentContainerStyle={styles.container} keyboardShouldPersistTaps="handled">
                <View style={styles.brandContainer}>
                    <View style={styles.logoCircle}>
                        <Ionicons name="construct" size={40} color="#fff" />
                    </View>
                    <Text style={styles.brandTitle}>Create Account</Text>
                    <Text style={styles.brandSubtitle}>Register with your enterprise email</Text>
                </View>

                <View style={styles.card}>
                    {error ? (
                        <View style={styles.errorBanner}>
                            <Text style={styles.errorText}>{error}</Text>
                        </View>
                    ) : null}

                    {[
                        { icon: 'person-outline', placeholder: 'Full name', value: name, setter: setName },
                        { icon: 'mail-outline', placeholder: 'Enterprise email', value: email, setter: setEmail, keyboard: 'email-address' as const },
                        { icon: 'lock-closed-outline', placeholder: 'Password', value: password, setter: setPassword, secure: true },
                    ].map(({ icon, placeholder, value, setter, keyboard, secure }) => (
                        <View key={placeholder} style={styles.inputWrapper}>
                            <Ionicons name={icon as any} size={18} color="#9CA3AF" style={styles.inputIcon} />
                            <TextInput
                                style={styles.input}
                                placeholder={placeholder}
                                placeholderTextColor="#9CA3AF"
                                keyboardType={keyboard}
                                autoCapitalize="none"
                                secureTextEntry={secure}
                                value={value}
                                onChangeText={setter}
                            />
                        </View>
                    ))}

                    <TouchableOpacity style={styles.primaryBtn} onPress={handleRegister} disabled={isLoading}>
                        {isLoading ? <ActivityIndicator color="#fff" /> : <Text style={styles.primaryBtnText}>Create Account</Text>}
                    </TouchableOpacity>

                    <TouchableOpacity onPress={() => navigation.goBack()} style={styles.backLink}>
                        <Text style={styles.backText}>Already have an account? <Text style={styles.highlight}>Sign In</Text></Text>
                    </TouchableOpacity>
                </View>
            </ScrollView>
        </KeyboardAvoidingView>
    );
}

const styles = StyleSheet.create({
    flex: { flex: 1, backgroundColor: '#F97316' },
    container: { flexGrow: 1, justifyContent: 'center', padding: 24 },
    brandContainer: { alignItems: 'center', marginBottom: 28 },
    logoCircle: { width: 64, height: 64, borderRadius: 32, backgroundColor: 'rgba(255,255,255,0.25)', alignItems: 'center', justifyContent: 'center', marginBottom: 10 },
    brandTitle: { fontSize: 26, fontWeight: '800', color: '#fff' },
    brandSubtitle: { fontSize: 13, color: 'rgba(255,255,255,0.8)', marginTop: 4 },
    card: { backgroundColor: '#fff', borderRadius: 20, padding: 28, shadowColor: '#000', shadowOpacity: 0.1, shadowRadius: 16, elevation: 8 },
    errorBanner: { backgroundColor: '#FEF2F2', borderRadius: 8, padding: 10, marginBottom: 12 },
    errorText: { color: '#EF4444', fontSize: 13 },
    inputWrapper: { flexDirection: 'row', alignItems: 'center', borderWidth: 1.5, borderColor: '#E5E7EB', borderRadius: 12, paddingHorizontal: 14, height: 52, marginBottom: 14, backgroundColor: '#F9FAFB' },
    inputIcon: { marginRight: 10 },
    input: { flex: 1, fontSize: 15, color: '#111827' },
    primaryBtn: { backgroundColor: '#F97316', borderRadius: 12, height: 52, alignItems: 'center', justifyContent: 'center', marginTop: 4 },
    primaryBtnText: { color: '#fff', fontSize: 16, fontWeight: '700' },
    backLink: { marginTop: 20, alignItems: 'center' },
    backText: { fontSize: 14, color: '#6B7280' },
    highlight: { color: '#F97316', fontWeight: '600' },
});
