// Edit Profile Screen — allows user to update their own profile
// Managers can also reach this screen to edit a technician's profile

import React, { useState, useEffect } from 'react';
import {
    View, Text, StyleSheet, TextInput, TouchableOpacity,
    ScrollView, Alert, ActivityIndicator, Switch, Modal, Pressable,
} from 'react-native';
import { Ionicons } from '@expo/vector-icons';
import { useRoute, useNavigation } from '@react-navigation/native';
import { User, ScheduleSlot } from '../../../domain/entities/User';
import { vendorService } from '../../../data/api/vendorService';
import { mockUserService } from '../../../data/mock/MockUserService';
import { isMockMode } from '../../../data/api/apiClient';
import { useAuth } from '../../navigation/AuthContext';

const DAY_NAMES = ['Sun', 'Mon', 'Tue', 'Wed', 'Thu', 'Fri', 'Sat'];
const DEFAULT_SCHEDULE: ScheduleSlot[] = [
    { dayOfWeek: 1, startTime: '08:00', endTime: '17:00' },
    { dayOfWeek: 2, startTime: '08:00', endTime: '17:00' },
    { dayOfWeek: 3, startTime: '08:00', endTime: '17:00' },
    { dayOfWeek: 4, startTime: '08:00', endTime: '17:00' },
    { dayOfWeek: 5, startTime: '08:00', endTime: '17:00' },
];
const COUNTRY_OPTIONS = [
    { iso: 'AF', name: 'Afghanistan', code: '+93' },
    { iso: 'AL', name: 'Albania', code: '+355' },
    { iso: 'DZ', name: 'Algeria', code: '+213' },
    { iso: 'AD', name: 'Andorra', code: '+376' },
    { iso: 'AO', name: 'Angola', code: '+244' },
    { iso: 'AG', name: 'Antigua and Barbuda', code: '+1' },
    { iso: 'AR', name: 'Argentina', code: '+54' },
    { iso: 'AM', name: 'Armenia', code: '+374' },
    { iso: 'AU', name: 'Australia', code: '+61' },
    { iso: 'AT', name: 'Austria', code: '+43' },
    { iso: 'AZ', name: 'Azerbaijan', code: '+994' },
    { iso: 'BS', name: 'Bahamas', code: '+1' },
    { iso: 'BH', name: 'Bahrain', code: '+973' },
    { iso: 'BD', name: 'Bangladesh', code: '+880' },
    { iso: 'BB', name: 'Barbados', code: '+1' },
    { iso: 'BY', name: 'Belarus', code: '+375' },
    { iso: 'BE', name: 'Belgium', code: '+32' },
    { iso: 'BZ', name: 'Belize', code: '+501' },
    { iso: 'BJ', name: 'Benin', code: '+229' },
    { iso: 'BT', name: 'Bhutan', code: '+975' },
    { iso: 'BO', name: 'Bolivia', code: '+591' },
    { iso: 'BA', name: 'Bosnia and Herzegovina', code: '+387' },
    { iso: 'BW', name: 'Botswana', code: '+267' },
    { iso: 'BR', name: 'Brazil', code: '+55' },
    { iso: 'BN', name: 'Brunei', code: '+673' },
    { iso: 'BG', name: 'Bulgaria', code: '+359' },
    { iso: 'BF', name: 'Burkina Faso', code: '+226' },
    { iso: 'BI', name: 'Burundi', code: '+257' },
    { iso: 'KH', name: 'Cambodia', code: '+855' },
    { iso: 'CM', name: 'Cameroon', code: '+237' },
    { iso: 'CA', name: 'Canada', code: '+1' },
    { iso: 'CV', name: 'Cape Verde', code: '+238' },
    { iso: 'CF', name: 'Central African Republic', code: '+236' },
    { iso: 'TD', name: 'Chad', code: '+235' },
    { iso: 'CL', name: 'Chile', code: '+56' },
    { iso: 'CN', name: 'China', code: '+86' },
    { iso: 'CO', name: 'Colombia', code: '+57' },
    { iso: 'KM', name: 'Comoros', code: '+269' },
    { iso: 'CG', name: 'Congo', code: '+242' },
    { iso: 'CR', name: 'Costa Rica', code: '+506' },
    { iso: 'CI', name: 'Cote d Ivoire', code: '+225' },
    { iso: 'HR', name: 'Croatia', code: '+385' },
    { iso: 'CU', name: 'Cuba', code: '+53' },
    { iso: 'CY', name: 'Cyprus', code: '+357' },
    { iso: 'CZ', name: 'Czech Republic', code: '+420' },
    { iso: 'DK', name: 'Denmark', code: '+45' },
    { iso: 'DJ', name: 'Djibouti', code: '+253' },
    { iso: 'DM', name: 'Dominica', code: '+1' },
    { iso: 'DO', name: 'Dominican Republic', code: '+1' },
    { iso: 'EC', name: 'Ecuador', code: '+593' },
    { iso: 'EG', name: 'Egypt', code: '+20' },
    { iso: 'SV', name: 'El Salvador', code: '+503' },
    { iso: 'GQ', name: 'Equatorial Guinea', code: '+240' },
    { iso: 'ER', name: 'Eritrea', code: '+291' },
    { iso: 'EE', name: 'Estonia', code: '+372' },
    { iso: 'SZ', name: 'Eswatini', code: '+268' },
    { iso: 'ET', name: 'Ethiopia', code: '+251' },
    { iso: 'FJ', name: 'Fiji', code: '+679' },
    { iso: 'FI', name: 'Finland', code: '+358' },
    { iso: 'FR', name: 'France', code: '+33' },
    { iso: 'GA', name: 'Gabon', code: '+241' },
    { iso: 'GM', name: 'Gambia', code: '+220' },
    { iso: 'GE', name: 'Georgia', code: '+995' },
    { iso: 'DE', name: 'Germany', code: '+49' },
    { iso: 'GH', name: 'Ghana', code: '+233' },
    { iso: 'GR', name: 'Greece', code: '+30' },
    { iso: 'GD', name: 'Grenada', code: '+1' },
    { iso: 'GT', name: 'Guatemala', code: '+502' },
    { iso: 'GN', name: 'Guinea', code: '+224' },
    { iso: 'GW', name: 'Guinea-Bissau', code: '+245' },
    { iso: 'GY', name: 'Guyana', code: '+592' },
    { iso: 'HT', name: 'Haiti', code: '+509' },
    { iso: 'HN', name: 'Honduras', code: '+504' },
    { iso: 'HK', name: 'Hong Kong', code: '+852' },
    { iso: 'HU', name: 'Hungary', code: '+36' },
    { iso: 'IS', name: 'Iceland', code: '+354' },
    { iso: 'IN', name: 'India', code: '+91' },
    { iso: 'ID', name: 'Indonesia', code: '+62' },
    { iso: 'IR', name: 'Iran', code: '+98' },
    { iso: 'IQ', name: 'Iraq', code: '+964' },
    { iso: 'IE', name: 'Ireland', code: '+353' },
    { iso: 'IL', name: 'Israel', code: '+972' },
    { iso: 'IT', name: 'Italy', code: '+39' },
    { iso: 'JM', name: 'Jamaica', code: '+1' },
    { iso: 'JP', name: 'Japan', code: '+81' },
    { iso: 'JO', name: 'Jordan', code: '+962' },
    { iso: 'KZ', name: 'Kazakhstan', code: '+7' },
    { iso: 'KE', name: 'Kenya', code: '+254' },
    { iso: 'KI', name: 'Kiribati', code: '+686' },
    { iso: 'XK', name: 'Kosovo', code: '+383' },
    { iso: 'KW', name: 'Kuwait', code: '+965' },
    { iso: 'KG', name: 'Kyrgyzstan', code: '+996' },
    { iso: 'LA', name: 'Laos', code: '+856' },
    { iso: 'LV', name: 'Latvia', code: '+371' },
    { iso: 'LB', name: 'Lebanon', code: '+961' },
    { iso: 'LS', name: 'Lesotho', code: '+266' },
    { iso: 'LR', name: 'Liberia', code: '+231' },
    { iso: 'LY', name: 'Libya', code: '+218' },
    { iso: 'LI', name: 'Liechtenstein', code: '+423' },
    { iso: 'LT', name: 'Lithuania', code: '+370' },
    { iso: 'LU', name: 'Luxembourg', code: '+352' },
    { iso: 'MG', name: 'Madagascar', code: '+261' },
    { iso: 'MW', name: 'Malawi', code: '+265' },
    { iso: 'MY', name: 'Malaysia', code: '+60' },
    { iso: 'MV', name: 'Maldives', code: '+960' },
    { iso: 'ML', name: 'Mali', code: '+223' },
    { iso: 'MT', name: 'Malta', code: '+356' },
    { iso: 'MH', name: 'Marshall Islands', code: '+692' },
    { iso: 'MR', name: 'Mauritania', code: '+222' },
    { iso: 'MU', name: 'Mauritius', code: '+230' },
    { iso: 'MX', name: 'Mexico', code: '+52' },
    { iso: 'FM', name: 'Micronesia', code: '+691' },
    { iso: 'MD', name: 'Moldova', code: '+373' },
    { iso: 'MC', name: 'Monaco', code: '+377' },
    { iso: 'MN', name: 'Mongolia', code: '+976' },
    { iso: 'ME', name: 'Montenegro', code: '+382' },
    { iso: 'MA', name: 'Morocco', code: '+212' },
    { iso: 'MZ', name: 'Mozambique', code: '+258' },
    { iso: 'MM', name: 'Myanmar', code: '+95' },
    { iso: 'NA', name: 'Namibia', code: '+264' },
    { iso: 'NR', name: 'Nauru', code: '+674' },
    { iso: 'NP', name: 'Nepal', code: '+977' },
    { iso: 'NL', name: 'Netherlands', code: '+31' },
    { iso: 'NZ', name: 'New Zealand', code: '+64' },
    { iso: 'NI', name: 'Nicaragua', code: '+505' },
    { iso: 'NE', name: 'Niger', code: '+227' },
    { iso: 'NG', name: 'Nigeria', code: '+234' },
    { iso: 'KP', name: 'North Korea', code: '+850' },
    { iso: 'MK', name: 'North Macedonia', code: '+389' },
    { iso: 'NO', name: 'Norway', code: '+47' },
    { iso: 'OM', name: 'Oman', code: '+968' },
    { iso: 'PK', name: 'Pakistan', code: '+92' },
    { iso: 'PA', name: 'Panama', code: '+507' },
    { iso: 'PG', name: 'Papua New Guinea', code: '+675' },
    { iso: 'PY', name: 'Paraguay', code: '+595' },
    { iso: 'PE', name: 'Peru', code: '+51' },
    { iso: 'PH', name: 'Philippines', code: '+63' },
    { iso: 'PL', name: 'Poland', code: '+48' },
    { iso: 'PT', name: 'Portugal', code: '+351' },
    { iso: 'QA', name: 'Qatar', code: '+974' },
    { iso: 'RO', name: 'Romania', code: '+40' },
    { iso: 'RU', name: 'Russia', code: '+7' },
    { iso: 'RW', name: 'Rwanda', code: '+250' },
    { iso: 'KN', name: 'Saint Kitts and Nevis', code: '+1' },
    { iso: 'LC', name: 'Saint Lucia', code: '+1' },
    { iso: 'VC', name: 'Saint Vincent and the Grenadines', code: '+1' },
    { iso: 'WS', name: 'Samoa', code: '+685' },
    { iso: 'SM', name: 'San Marino', code: '+378' },
    { iso: 'ST', name: 'Sao Tome and Principe', code: '+239' },
    { iso: 'SA', name: 'Saudi Arabia', code: '+966' },
    { iso: 'SN', name: 'Senegal', code: '+221' },
    { iso: 'RS', name: 'Serbia', code: '+381' },
    { iso: 'SC', name: 'Seychelles', code: '+248' },
    { iso: 'SL', name: 'Sierra Leone', code: '+232' },
    { iso: 'SG', name: 'Singapore', code: '+65' },
    { iso: 'SK', name: 'Slovakia', code: '+421' },
    { iso: 'SI', name: 'Slovenia', code: '+386' },
    { iso: 'SB', name: 'Solomon Islands', code: '+677' },
    { iso: 'SO', name: 'Somalia', code: '+252' },
    { iso: 'ZA', name: 'South Africa', code: '+27' },
    { iso: 'KR', name: 'South Korea', code: '+82' },
    { iso: 'SS', name: 'South Sudan', code: '+211' },
    { iso: 'ES', name: 'Spain', code: '+34' },
    { iso: 'LK', name: 'Sri Lanka', code: '+94' },
    { iso: 'SD', name: 'Sudan', code: '+249' },
    { iso: 'SR', name: 'Suriname', code: '+597' },
    { iso: 'SE', name: 'Sweden', code: '+46' },
    { iso: 'CH', name: 'Switzerland', code: '+41' },
    { iso: 'SY', name: 'Syria', code: '+963' },
    { iso: 'TW', name: 'Taiwan', code: '+886' },
    { iso: 'TJ', name: 'Tajikistan', code: '+992' },
    { iso: 'TZ', name: 'Tanzania', code: '+255' },
    { iso: 'TH', name: 'Thailand', code: '+66' },
    { iso: 'TL', name: 'Timor-Leste', code: '+670' },
    { iso: 'TG', name: 'Togo', code: '+228' },
    { iso: 'TO', name: 'Tonga', code: '+676' },
    { iso: 'TT', name: 'Trinidad and Tobago', code: '+1' },
    { iso: 'TN', name: 'Tunisia', code: '+216' },
    { iso: 'TR', name: 'Turkey', code: '+90' },
    { iso: 'TM', name: 'Turkmenistan', code: '+993' },
    { iso: 'TV', name: 'Tuvalu', code: '+688' },
    { iso: 'UG', name: 'Uganda', code: '+256' },
    { iso: 'UA', name: 'Ukraine', code: '+380' },
    { iso: 'AE', name: 'United Arab Emirates', code: '+971' },
    { iso: 'GB', name: 'United Kingdom', code: '+44' },
    { iso: 'US', name: 'United States', code: '+1' },
    { iso: 'UY', name: 'Uruguay', code: '+598' },
    { iso: 'UZ', name: 'Uzbekistan', code: '+998' },
    { iso: 'VU', name: 'Vanuatu', code: '+678' },
    { iso: 'VA', name: 'Vatican City', code: '+39' },
    { iso: 'VE', name: 'Venezuela', code: '+58' },
    { iso: 'VN', name: 'Vietnam', code: '+84' },
    { iso: 'YE', name: 'Yemen', code: '+967' },
    { iso: 'ZM', name: 'Zambia', code: '+260' },
    { iso: 'ZW', name: 'Zimbabwe', code: '+263' },
];
const DEFAULT_COUNTRY = COUNTRY_OPTIONS[0];

function phoneDigitsOnly(value = ''): string {
    return value.replace(/\D/g, '').slice(0, 15);
}

function countryForPhone(value?: string) {
    const digits = phoneDigitsOnly(value);
    return COUNTRY_OPTIONS
        .filter((country) => digits.startsWith(phoneDigitsOnly(country.code)))
        .sort((a, b) => phoneDigitsOnly(b.code).length - phoneDigitsOnly(a.code).length)[0] ?? DEFAULT_COUNTRY;
}

function phoneInputValue(value: string, countryCode: string): string {
    const digits = phoneDigitsOnly(value);
    const countryDigits = phoneDigitsOnly(countryCode);
    return digits.startsWith(countryDigits) ? digits.slice(countryDigits.length) : digits;
}

function toStoredPhone(value: string, countryCode: string): string | undefined {
    const digits = phoneDigitsOnly(value);
    return digits ? `${countryCode}${digits}` : undefined;
}

function normalizeSchedule(schedule: ScheduleSlot[]): string {
    return JSON.stringify([...schedule].sort((a, b) => a.dayOfWeek - b.dayOfWeek));
}

function normalizeSkills(value: string): string {
    return value.split(',').map((s) => s.trim()).filter(Boolean).join(',');
}

export default function EditProfileScreen() {
    const navigation = useNavigation<any>();
    const route = useRoute<any>();
    const { user: authUser, updateUser } = useAuth();

    // If a targetUser is passed (manager editing a technician), use that; otherwise edit self
    const targetUser: User | undefined = route.params?.targetUser;
    const isEditingSelf = !targetUser || targetUser.id === authUser?.id;
    const baseUser = targetUser ?? authUser;

    const [name, setName] = useState(baseUser?.name ?? '');
    const [email, setEmail] = useState(baseUser?.email ?? '');
    const initialCountry = countryForPhone(baseUser?.phone);
    const [selectedCountry, setSelectedCountry] = useState(initialCountry);
    const [countryPickerVisible, setCountryPickerVisible] = useState(false);
    const [savedVisible, setSavedVisible] = useState(false);
    const [phone, setPhone] = useState(phoneInputValue(baseUser?.phone ?? '', initialCountry.code));
    const [address, setAddress] = useState(baseUser?.address ?? '');
    const [skills, setSkills] = useState((baseUser?.skills ?? []).join(', '));
    const [maxTasks, setMaxTasks] = useState(String(baseUser?.maxConcurrentTasks ?? ''));
    const [schedule, setSchedule] = useState<ScheduleSlot[]>(baseUser?.schedule ?? DEFAULT_SCHEDULE);
    const [saving, setSaving] = useState(false);

    useEffect(() => {
        if (baseUser) {
            setName(baseUser.name);
            setEmail(baseUser.email);
            const nextCountry = countryForPhone(baseUser.phone);
            setSelectedCountry(nextCountry);
            setPhone(phoneInputValue(baseUser.phone ?? '', nextCountry.code));
            setAddress(baseUser.address ?? '');
            setSkills((baseUser.skills ?? []).join(', '));
            setMaxTasks(String(baseUser.maxConcurrentTasks ?? ''));
            setSchedule(baseUser.schedule ?? DEFAULT_SCHEDULE);
        }
    }, [baseUser?.id]);

    const toggleDay = (dayOfWeek: number) => {
        const existing = schedule.find((s) => s.dayOfWeek === dayOfWeek);
        if (existing) {
            setSchedule(schedule.filter((s) => s.dayOfWeek !== dayOfWeek));
        } else {
            setSchedule([...schedule, { dayOfWeek, startTime: '08:00', endTime: '17:00' }].sort((a, b) => a.dayOfWeek - b.dayOfWeek));
        }
    };

    const updateScheduleTime = (dayOfWeek: number, field: 'startTime' | 'endTime', value: string) => {
        setSchedule(schedule.map((s) => s.dayOfWeek === dayOfWeek ? { ...s, [field]: value } : s));
    };

    const hasChanges = () => {
        if (!baseUser) return false;
        const storedCountry = countryForPhone(baseUser.phone);
        const storedPhone = phoneInputValue(baseUser.phone ?? '', storedCountry.code);
        return (
            name.trim() !== baseUser.name ||
            (!isEditingSelf && email.trim() !== baseUser.email) ||
            selectedCountry.code !== storedCountry.code ||
            phoneDigitsOnly(phone) !== storedPhone ||
            (address.trim() || undefined) !== (baseUser.address || undefined) ||
            normalizeSkills(skills) !== (baseUser.skills ?? []).map((s) => s.trim()).filter(Boolean).join(',') ||
            normalizeSchedule(schedule) !== normalizeSchedule(baseUser.schedule ?? DEFAULT_SCHEDULE) ||
            (maxTasks ? parseInt(maxTasks, 10) : undefined) !== baseUser.maxConcurrentTasks
        );
    };

    const handleSave = async () => {
        if (!name.trim()) {
            Alert.alert('Required', 'Name is required.');
            return;
        }
        if (!hasChanges()) {
            navigation.goBack();
            return;
        }
        setSaving(true);
        try {
            const updates: Partial<User> = {
                name: name.trim(),
                phone: toStoredPhone(phone, selectedCountry.code),
                address: address.trim() || undefined,
                skills: skills.split(',').map((s) => s.trim()).filter(Boolean),
                schedule,
                maxConcurrentTasks: maxTasks ? parseInt(maxTasks, 10) : undefined,
            };

            // Email changes are only allowed for non-self edits (manager editing tech)
            if (!isEditingSelf) {
                updates.email = email.trim();
            }

            if (isMockMode()) {
                await mockUserService.updateUser(baseUser!.id, updates);
            } else {
                const savedUser = await vendorService.updateTechnician(baseUser!.id, updates);
                Object.assign(updates, savedUser);
            }
            if (isEditingSelf) {
                updateUser(updates);
            }
            setSavedVisible(true);
        } catch (e: any) {
            Alert.alert('Error', e?.message ?? 'Failed to update profile');
        } finally {
            setSaving(false);
        }
    };

    return (
        <View style={styles.screen}>
            {/* Header */}
            <View style={styles.header}>
                <TouchableOpacity onPress={() => navigation.goBack()} style={styles.backBtn}>
                    <Ionicons name="arrow-back" size={22} color="#111827" />
                </TouchableOpacity>
                <Text style={styles.headerTitle}>
                    {isEditingSelf ? 'Edit My Profile' : `Edit ${baseUser?.name}`}
                </Text>
                <TouchableOpacity onPress={handleSave} disabled={saving}>
                    {saving
                        ? <ActivityIndicator size="small" color="#F97316" />
                        : <Text style={styles.saveBtn}>Save</Text>}
                </TouchableOpacity>
            </View>

            <ScrollView contentContainerStyle={styles.content} keyboardShouldPersistTaps="handled">
                {/* Basic Info */}
                <View style={styles.section}>
                    <Text style={styles.sectionTitle}>BASIC INFORMATION</Text>
                    {[
                        { label: 'Full Name', icon: 'person-outline', value: name, setter: setName, placeholder: 'Your name' },
                        { label: 'Email', icon: 'mail-outline', value: email, setter: setEmail, placeholder: 'email@company.com', editable: !isEditingSelf, keyboard: 'email-address' as const },
                        { label: 'Phone', icon: 'call-outline', value: phone, setter: (value: string) => setPhone(phoneDigitsOnly(value)), placeholder: '5550100', keyboard: 'phone-pad' as const, phone: true },
                        { label: 'Address', icon: 'location-outline', value: address, setter: setAddress, placeholder: '123 Main St, City, State' },
                    ].map(({ label, icon, value, setter, placeholder, editable = true, keyboard, phone: isPhone }) => (
                        <View key={label} style={styles.formGroup}>
                            <Text style={styles.formLabel}>{label}</Text>
                            <View style={[styles.inputWrap, !editable && styles.inputDisabled]}>
                                <Ionicons name={icon as any} size={16} color={editable ? '#9CA3AF' : '#D1D5DB'} style={{ marginRight: 8 }} />
                                {isPhone ? (
                                    <Pressable style={styles.countryCodePill} onPress={() => setCountryPickerVisible(true)}>
                                        <Text style={styles.countryCodeText} numberOfLines={1}>
                                            {selectedCountry.iso} {selectedCountry.code}
                                        </Text>
                                        <Ionicons name="chevron-down" size={14} color="#C2410C" />
                                    </Pressable>
                                ) : null}
                                <TextInput
                                    style={[styles.input, !editable && { color: '#9CA3AF' }]}
                                    value={value}
                                    onChangeText={setter}
                                    placeholder={placeholder}
                                    placeholderTextColor="#D1D5DB"
                                    editable={editable}
                                    keyboardType={keyboard}
                                    maxLength={isPhone ? 15 : undefined}
                                    autoCapitalize="none"
                                />
                            </View>
                        </View>
                    ))}
                </View>

                {/* Skills (technician/manager) */}
                {baseUser?.role !== 'admin' ? (
                    <View style={styles.section}>
                        <Text style={styles.sectionTitle}>SKILLS & CAPACITY</Text>
                        <View style={styles.formGroup}>
                            <Text style={styles.formLabel}>Skills (comma-separated)</Text>
                            <View style={styles.inputWrap}>
                                <Ionicons name="build-outline" size={16} color="#9CA3AF" style={{ marginRight: 8 }} />
                                <TextInput
                                    style={styles.input}
                                    value={skills}
                                    onChangeText={setSkills}
                                    placeholder="Fiber, Installation, Repair"
                                    placeholderTextColor="#D1D5DB"
                                />
                            </View>
                        </View>
                        {baseUser?.role === 'technician' ? (
                            <View style={styles.formGroup}>
                                <Text style={styles.formLabel}>Max Concurrent Tasks</Text>
                                <View style={styles.inputWrap}>
                                    <Ionicons name="layers-outline" size={16} color="#9CA3AF" style={{ marginRight: 8 }} />
                                    <TextInput
                                        style={styles.input}
                                        value={maxTasks}
                                        onChangeText={setMaxTasks}
                                        placeholder="5"
                                        placeholderTextColor="#D1D5DB"
                                        keyboardType="number-pad"
                                    />
                                </View>
                            </View>
                        ) : null}
                    </View>
                ) : null}

                {/* Schedule */}
                {baseUser?.role === 'technician' ? (
                    <View style={styles.section}>
                        <Text style={styles.sectionTitle}>WORK SCHEDULE</Text>
                        {DAY_NAMES.map((dayName, idx) => {
                            const slot = schedule.find((s) => s.dayOfWeek === idx);
                            const isActive = !!slot;
                            return (
                                <View key={idx} style={styles.scheduleDay}>
                                    <View style={styles.scheduleDayHeader}>
                                        <Text style={[styles.dayName, isActive && styles.dayNameActive]}>{dayName}</Text>
                                        <Switch
                                            value={isActive}
                                            onValueChange={() => toggleDay(idx)}
                                            trackColor={{ false: '#E5E7EB', true: '#FDBA74' }}
                                            thumbColor={isActive ? '#F97316' : '#f4f3f4'}
                                        />
                                    </View>
                                    {isActive ? (
                                        <View style={styles.timeRow}>
                                            <View style={styles.timeInputWrap}>
                                                <Text style={styles.timeLabel}>Start</Text>
                                                <TextInput
                                                    style={styles.timeInput}
                                                    value={slot!.startTime}
                                                    onChangeText={(v) => updateScheduleTime(idx, 'startTime', v)}
                                                    placeholder="08:00"
                                                    placeholderTextColor="#D1D5DB"
                                                />
                                            </View>
                                            <Ionicons name="arrow-forward" size={14} color="#9CA3AF" />
                                            <View style={styles.timeInputWrap}>
                                                <Text style={styles.timeLabel}>End</Text>
                                                <TextInput
                                                    style={styles.timeInput}
                                                    value={slot!.endTime}
                                                    onChangeText={(v) => updateScheduleTime(idx, 'endTime', v)}
                                                    placeholder="17:00"
                                                    placeholderTextColor="#D1D5DB"
                                                />
                                            </View>
                                        </View>
                                    ) : null}
                                </View>
                            );
                        })}
                    </View>
                ) : null}
            </ScrollView>

            <Modal
                visible={countryPickerVisible}
                transparent
                animationType="fade"
                onRequestClose={() => setCountryPickerVisible(false)}
            >
                <Pressable style={styles.countryModalOverlay} onPress={() => setCountryPickerVisible(false)}>
                    <View style={styles.countryModalCard}>
                        <Text style={styles.countryModalTitle}>Select country code</Text>
                        <ScrollView style={styles.countryList} showsVerticalScrollIndicator>
                            {COUNTRY_OPTIONS.map((country) => {
                                const active = country.name === selectedCountry.name && country.code === selectedCountry.code;
                                return (
                                    <Pressable
                                        key={`${country.iso}-${country.name}-${country.code}`}
                                        style={[styles.countryOption, active && styles.countryOptionActive]}
                                        onPress={() => {
                                            setSelectedCountry(country);
                                            setCountryPickerVisible(false);
                                        }}
                                    >
                                        <Text style={[styles.countryOptionText, active && styles.countryOptionTextActive]} numberOfLines={1}>
                                            {country.name}
                                        </Text>
                                        <Text style={[styles.countryOptionCode, active && styles.countryOptionTextActive]}>
                                            {country.code}
                                        </Text>
                                    </Pressable>
                                );
                            })}
                        </ScrollView>
                    </View>
                </Pressable>
            </Modal>

            <Modal
                visible={savedVisible}
                transparent
                animationType="fade"
                onRequestClose={() => {
                    setSavedVisible(false);
                    navigation.goBack();
                }}
            >
                <View style={styles.appDialogOverlay}>
                    <View style={styles.appDialogCard}>
                        <View style={styles.appDialogIcon}>
                            <Ionicons name="checkmark" size={22} color="#F97316" />
                        </View>
                        <Text style={styles.appDialogTitle}>Saved</Text>
                        <Text style={styles.appDialogMessage}>Profile updated successfully.</Text>
                        <TouchableOpacity
                            style={styles.appDialogPrimaryButton}
                            onPress={() => {
                                setSavedVisible(false);
                                navigation.goBack();
                            }}
                        >
                            <Text style={styles.appDialogPrimaryText}>OK</Text>
                        </TouchableOpacity>
                    </View>
                </View>
            </Modal>
        </View>
    );
}

const styles = StyleSheet.create({
    screen: { flex: 1, backgroundColor: '#F9FAFB' },
    header: { flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', padding: 16, paddingTop: 52, backgroundColor: '#fff', borderBottomWidth: 1, borderBottomColor: '#F3F4F6' },
    backBtn: { width: 36, height: 36, borderRadius: 18, backgroundColor: '#F3F4F6', alignItems: 'center', justifyContent: 'center' },
    headerTitle: { fontSize: 18, fontWeight: '700', color: '#111827', flex: 1, textAlign: 'center' },
    saveBtn: { fontSize: 16, fontWeight: '700', color: '#F97316' },
    content: { padding: 16, paddingBottom: 40 },
    section: { backgroundColor: '#fff', borderRadius: 14, padding: 16, marginBottom: 12, shadowColor: '#000', shadowOpacity: 0.04, shadowRadius: 8, elevation: 2 },
    sectionTitle: { fontSize: 12, fontWeight: '700', color: '#9CA3AF', marginBottom: 14, letterSpacing: 1 },
    formGroup: { marginBottom: 14 },
    formLabel: { fontSize: 13, fontWeight: '600', color: '#374151', marginBottom: 6 },
    inputWrap: { flexDirection: 'row', alignItems: 'center', borderWidth: 1.5, borderColor: '#E5E7EB', borderRadius: 12, paddingHorizontal: 12, height: 48, backgroundColor: '#F9FAFB' },
    inputDisabled: { backgroundColor: '#F3F4F6', borderColor: '#F3F4F6' },
    input: { flex: 1, fontSize: 15, color: '#111827' },
    countryCodePill: { height: 30, width: 82, borderRadius: 8, backgroundColor: '#FFF7ED', borderWidth: 1, borderColor: '#FED7AA', paddingHorizontal: 8, flexDirection: 'row', alignItems: 'center', justifyContent: 'center', gap: 4, marginRight: 8 },
    countryCodeText: { fontSize: 13, fontWeight: '800', color: '#C2410C' },
    countryModalOverlay: { flex: 1, backgroundColor: 'rgba(15, 23, 42, 0.42)', alignItems: 'center', justifyContent: 'center', padding: 20 },
    countryModalCard: { width: '100%', maxWidth: 340, maxHeight: '78%', backgroundColor: '#FFFFFF', borderRadius: 16, padding: 16, shadowColor: '#0F172A', shadowOpacity: 0.18, shadowRadius: 18, elevation: 10 },
    countryModalTitle: { fontSize: 16, fontWeight: '800', color: '#111827', marginBottom: 12 },
    countryList: { maxHeight: 520 },
    countryOption: { minHeight: 46, borderRadius: 12, paddingHorizontal: 12, flexDirection: 'row', alignItems: 'center', justifyContent: 'space-between', marginBottom: 6, backgroundColor: '#F9FAFB', borderWidth: 1, borderColor: '#F3F4F6' },
    countryOptionActive: { backgroundColor: '#FFF7ED', borderColor: '#FDBA74' },
    countryOptionText: { flex: 1, fontSize: 14, fontWeight: '700', color: '#374151', marginRight: 10 },
    countryOptionCode: { fontSize: 14, fontWeight: '800', color: '#C2410C' },
    countryOptionTextActive: { color: '#C2410C' },
    appDialogOverlay: { flex: 1, backgroundColor: 'rgba(15, 23, 42, 0.42)', alignItems: 'center', justifyContent: 'center', padding: 20 },
    appDialogCard: { width: '100%', maxWidth: 340, backgroundColor: '#FFFFFF', borderRadius: 18, padding: 18, shadowColor: '#0F172A', shadowOpacity: 0.18, shadowRadius: 18, elevation: 10 },
    appDialogIcon: { width: 44, height: 44, borderRadius: 22, backgroundColor: '#FFF7ED', alignItems: 'center', justifyContent: 'center', marginBottom: 12 },
    appDialogTitle: { fontSize: 18, fontWeight: '800', color: '#111827' },
    appDialogMessage: { marginTop: 8, fontSize: 14, lineHeight: 20, color: '#374151' },
    appDialogPrimaryButton: { alignSelf: 'flex-end', marginTop: 20, borderRadius: 10, backgroundColor: '#F97316', paddingHorizontal: 18, paddingVertical: 10 },
    appDialogPrimaryText: { color: '#FFFFFF', fontSize: 13, fontWeight: '800' },
    scheduleDay: { marginBottom: 12, borderBottomWidth: 1, borderBottomColor: '#F3F4F6', paddingBottom: 12 },
    scheduleDayHeader: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center' },
    dayName: { fontSize: 15, fontWeight: '500', color: '#9CA3AF' },
    dayNameActive: { color: '#111827', fontWeight: '700' },
    timeRow: { flexDirection: 'row', alignItems: 'center', gap: 10, marginTop: 8 },
    timeInputWrap: { flex: 1 },
    timeLabel: { fontSize: 11, color: '#9CA3AF', marginBottom: 4 },
    timeInput: { borderWidth: 1, borderColor: '#E5E7EB', borderRadius: 8, paddingHorizontal: 10, height: 36, fontSize: 14, color: '#111827', backgroundColor: '#F9FAFB', textAlign: 'center' },
});
